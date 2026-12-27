#include <jni.h>
#include <android/log.h>

#include <oboe/Oboe.h>
#include <oboe/FullDuplexStream.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <chrono>
#include <memory>
#include <mutex>
#include <sstream>
#include <string>
#include <time.h>
#include <vector>

namespace {
constexpr char kTag[] = "RZAudioEngine";
constexpr int32_t kRequestedSampleRate = 48000;
constexpr int32_t kInputChannels = 1;
constexpr int32_t kOutputChannels = 2;
constexpr uint32_t kCaptureCapacity = 1u << 19;   // 10.9 seconds at 48 kHz.
constexpr uint32_t kPlaybackCapacity = 1u << 20;  // 10.9 seconds, stereo frames.

class FloatSpscRing {
public:
    explicit FloatSpscRing(uint32_t capacity)
        : mData(capacity), mCapacity(capacity), mMask(capacity - 1) {}

    uint32_t write(const float *source, uint32_t count) noexcept {
        const uint32_t writeIndex = mWrite.load(std::memory_order_relaxed);
        const uint32_t readIndex = mRead.load(std::memory_order_acquire);
        const uint32_t available = mCapacity - (writeIndex - readIndex);
        const uint32_t accepted = std::min(count, available);
        for (uint32_t i = 0; i < accepted; ++i) {
            mData[(writeIndex + i) & mMask] = source[i];
        }
        mWrite.store(writeIndex + accepted, std::memory_order_release);
        return accepted;
    }

    uint32_t read(float *destination, uint32_t count) noexcept {
        const uint32_t readIndex = mRead.load(std::memory_order_relaxed);
        const uint32_t writeIndex = mWrite.load(std::memory_order_acquire);
        const uint32_t available = writeIndex - readIndex;
        const uint32_t taken = std::min(count, available);
        for (uint32_t i = 0; i < taken; ++i) {
            destination[i] = mData[(readIndex + i) & mMask];
        }
        mRead.store(readIndex + taken, std::memory_order_release);
        return taken;
    }

    void reset() noexcept {
        // Called only while streams are stopped; discard any stale session samples.
        mRead.store(0, std::memory_order_relaxed);
        mWrite.store(0, std::memory_order_relaxed);
    }

    uint32_t availableToRead() const noexcept {
        return mWrite.load(std::memory_order_acquire) -
               mRead.load(std::memory_order_acquire);
    }

private:
    std::vector<float> mData;
    const uint32_t mCapacity;
    const uint32_t mMask;
    alignas(64) std::atomic<uint32_t> mWrite{0};
    alignas(64) std::atomic<uint32_t> mRead{0};
};

class AudioEngine;

class StreamErrorCallback final : public oboe::AudioStreamErrorCallback {
public:
    explicit StreamErrorCallback(AudioEngine *engine) : mEngine(engine) {}
    void onErrorAfterClose(oboe::AudioStream *stream, oboe::Result error) override;
private:
    AudioEngine *mEngine;
};

class AudioEngine final : public oboe::FullDuplexStream {
public:
    AudioEngine()
        : mCaptureRing(kCaptureCapacity),
          mPlaybackRing(kPlaybackCapacity),
          mErrorCallback(this) {}

    ~AudioEngine() override { stop(); }

    oboe::Result start() override {
        std::lock_guard<std::mutex> guard(mLifecycleMutex);
        if (mRunning.load(std::memory_order_acquire)) return oboe::Result::OK;
        closeStreamsLocked();
        mLastDiagnostics.clear();
        mStreamSnapshotCapturedBeforeClose.store(false, std::memory_order_relaxed);
        mOutputStopped = false;
        mInputStopped = false;
        mLastError.store(0, std::memory_order_relaxed);
        mCaptureDropped.store(0, std::memory_order_relaxed);
        mPlaybackUnderrun.store(0, std::memory_order_relaxed);
        mCallbackCount.store(0, std::memory_order_relaxed);
        for (auto &bucket : mCallbackDurationBuckets) bucket.store(0, std::memory_order_relaxed);
        mCallbackDurationMaxUs.store(0, std::memory_order_relaxed);
        mCapturedFrames.store(0, std::memory_order_relaxed);
        const bool preservePreparedPlayback = mPlaybackSessionPrepared.exchange(false, std::memory_order_acq_rel);
        mCaptureRing.reset();
        if (!preservePreparedPlayback) mPlaybackRing.reset();
        mPlaybackArmed.store(false, std::memory_order_relaxed);
        mPlaybackStartCaptureFrame.store(-1, std::memory_order_relaxed);
        mPlayedFrames.store(0, std::memory_order_relaxed);

        auto result = openStreamsLocked(oboe::SharingMode::Exclusive);
        if (result != oboe::Result::OK) {
            closeStreamsLocked();
            result = openStreamsLocked(oboe::SharingMode::Shared);
        }
        if (result != oboe::Result::OK) {
            closeStreamsLocked();
            mLastError.store(static_cast<int32_t>(result), std::memory_order_release);
            return result;
        }

        setSharedInputStream(mInputStream);
        setSharedOutputStream(mOutputStream);
        setNumInputBurstsCushion(1);
        setMinimumFramesBeforeRead(0);
        result = oboe::FullDuplexStream::start();
        if (result != oboe::Result::OK) {
            closeStreamsLocked();
            mLastError.store(static_cast<int32_t>(result), std::memory_order_release);
            return result;
        }
        mRunning.store(true, std::memory_order_release);
        return oboe::Result::OK;
    }

    oboe::Result stop() override {
        std::lock_guard<std::mutex> guard(mLifecycleMutex);
        mRunning.store(false, std::memory_order_release);
        oboe::Result result = oboe::Result::OK;
        if (mInputStream && mOutputStream) {
            result = oboe::FullDuplexStream::stop();
            mOutputStopped = waitUntilStopped(mOutputStream);
            mInputStopped = waitUntilStopped(mInputStream);
        } else {
            mOutputStopped = !mOutputStream;
            mInputStopped = !mInputStream;
        }
        // Preserve negotiated stream properties and endpoint XRun counters after
        // stop requests complete (or timeout), but before closeStreamsLocked().
        mStreamSnapshotCapturedBeforeClose.store(true, std::memory_order_release);
        mLastDiagnostics = buildDiagnosticsLocked();
        closeStreamsLocked();
        return result;
    }

    oboe::Result preparePlaybackSession() {
        std::lock_guard<std::mutex> guard(mLifecycleMutex);
        if (mRunning.load(std::memory_order_acquire) || mOutputStream || mInputStream) {
            return oboe::Result::ErrorInvalidState;
        }
        mCaptureRing.reset();
        mPlaybackRing.reset();
        mCaptureDropped.store(0, std::memory_order_relaxed);
        mPlaybackUnderrun.store(0, std::memory_order_relaxed);
        mCapturedFrames.store(0, std::memory_order_relaxed);
        mPlayedFrames.store(0, std::memory_order_relaxed);
        mPlaybackArmed.store(false, std::memory_order_relaxed);
        mPlaybackStartCaptureFrame.store(-1, std::memory_order_relaxed);
        mPlaybackSessionPrepared.store(true, std::memory_order_release);
        return oboe::Result::OK;
    }

    bool armPlayback(uint32_t minimumBufferedSamples) noexcept {
        if (!mRunning.load(std::memory_order_acquire) || minimumBufferedSamples == 0 ||
            (minimumBufferedSamples & 1u) != 0u) return false;
        if (mPlaybackRing.availableToRead() < minimumBufferedSamples) return false;
        mPlaybackArmed.store(true, std::memory_order_release);
        return true;
    }

    void setMonitoring(bool enabled) noexcept {
        mMonitoring.store(enabled, std::memory_order_release);
    }

    void setDiagnosticMode(bool enabled) noexcept {
        mDiagnosticMode.store(enabled, std::memory_order_release);
    }

    uint32_t readCaptured(float *destination, uint32_t count) noexcept {
        return mCaptureRing.read(destination, count);
    }

    uint32_t queuePlayback(const float *source, uint32_t samples) noexcept {
        return mPlaybackRing.write(source, samples);
    }

    oboe::DataCallbackResult onBothStreamsReady(
            const void *inputData,
            int32_t numInputFrames,
            void *outputData,
            int32_t numOutputFrames) override {
        const auto callbackStart = std::chrono::steady_clock::now();
        auto *output = static_cast<float *>(outputData);
        const auto *input = static_cast<const float *>(inputData);
        const int32_t outputSamples = numOutputFrames * kOutputChannels;
        uint64_t captureFrameStart = mCapturedFrames.load(std::memory_order_relaxed);
        std::fill(output, output + outputSamples, 0.0f);

        const bool diagnosticMode = mDiagnosticMode.load(std::memory_order_acquire);
        if (input != nullptr && numInputFrames > 0) {
            captureFrameStart = mCapturedFrames.fetch_add(static_cast<uint64_t>(numInputFrames),
                                                           std::memory_order_relaxed);
            // The physical benchmark has no PCM consumer. Do not fill the capture
            // ring and mislabel its expected overflow as a hardware capture dropout.
            if (!diagnosticMode) {
                const uint32_t captured = mCaptureRing.write(
                    input, static_cast<uint32_t>(numInputFrames));
                if (captured < static_cast<uint32_t>(numInputFrames)) {
                    mCaptureDropped.fetch_add(
                        static_cast<uint64_t>(numInputFrames) - captured,
                        std::memory_order_relaxed);
                }
            }
        }

        // The physical benchmark does not enqueue playback PCM. Output silence is
        // intentional; an empty app queue is not an endpoint underrun/XRun.
        if (!diagnosticMode && mPlaybackArmed.load(std::memory_order_acquire)) {
            int64_t unsetFrame = -1;
            mPlaybackStartCaptureFrame.compare_exchange_strong(
                unsetFrame, static_cast<int64_t>(captureFrameStart),
                std::memory_order_release, std::memory_order_relaxed);
            const uint32_t playbackSamples = static_cast<uint32_t>(outputSamples);
            const uint32_t playbackRead = mPlaybackRing.read(output, playbackSamples);
            if (playbackRead < playbackSamples) {
                mPlaybackUnderrun.fetch_add(playbackSamples - playbackRead,
                                            std::memory_order_relaxed);
            }
        }

        if (input != nullptr && numInputFrames > 0 &&
            mMonitoring.load(std::memory_order_acquire)) {
            const float gain = mMonitorGain.load(std::memory_order_relaxed);
            const int32_t frames = std::min(numInputFrames, numOutputFrames);
            for (int32_t frame = 0; frame < frames; ++frame) {
                const float sample = input[frame] * gain;
                output[frame * 2] += sample;
                output[frame * 2 + 1] += sample;
            }
        }

        for (int32_t i = 0; i < outputSamples; ++i) {
            output[i] = std::max(-1.0f, std::min(1.0f, output[i]));
        }
        mPlayedFrames.fetch_add(static_cast<uint64_t>(numOutputFrames),
                                 std::memory_order_relaxed);
        mCallbackCount.fetch_add(1, std::memory_order_relaxed);
        const auto elapsedUs = static_cast<uint64_t>(std::chrono::duration_cast<std::chrono::microseconds>(
            std::chrono::steady_clock::now() - callbackStart).count());
        recordCallbackDuration(elapsedUs);
        return oboe::DataCallbackResult::Continue;
    }

    void onOutputErrorAfterClose(oboe::Result error) {
        // Error callbacks run on an Oboe-managed thread. Never take the lifecycle
        // mutex or close streams here; the owner thread performs stop/close.
        mRunning.store(false, std::memory_order_release);
        mLastError.store(static_cast<int32_t>(error), std::memory_order_release);
    }

    std::string diagnostics() {
        std::lock_guard<std::mutex> guard(mLifecycleMutex);
        if (!mLastDiagnostics.empty() && !mOutputStream && !mInputStream) {
            return mLastDiagnostics;
        }
        return buildDiagnosticsLocked();
    }

private:
    std::string buildDiagnosticsLocked() {
        std::ostringstream out;
        out << "{"
            << "\"running\":" << (mRunning.load() ? "true" : "false")
            << ",\"diagnosticMode\":" << (mDiagnosticMode.load() ? "true" : "false")
            << ",\"captureQueueMetricsApplicable\":" << (!mDiagnosticMode.load() ? "true" : "false")
            << ",\"playbackQueueMetricsApplicable\":" << (!mDiagnosticMode.load() ? "true" : "false")
            << ",\"streamSnapshotCapturedBeforeClose\":" << (mStreamSnapshotCapturedBeforeClose.load() ? "true" : "false")
            << ",\"outputStreamStopped\":" << (mOutputStopped ? "true" : "false")
            << ",\"inputStreamStopped\":" << (mInputStopped ? "true" : "false")
            << ",\"sampleRate\":" << (mOutputStream ? mOutputStream->getSampleRate() : 0)
            << ",\"inputSampleRate\":" << (mInputStream ? mInputStream->getSampleRate() : 0)
            << ",\"inputChannels\":" << (mInputStream ? mInputStream->getChannelCount() : 0)
            << ",\"outputChannels\":" << (mOutputStream ? mOutputStream->getChannelCount() : 0)
            << ",\"outputDeviceId\":" << (mOutputStream ? mOutputStream->getDeviceId() : -1)
            << ",\"inputDeviceId\":" << (mInputStream ? mInputStream->getDeviceId() : -1)
            << ",\"outputStreamRouteObserved\":" << (mOutputStream && mOutputStream->getDeviceId() >= 0 ? "true" : "false")
            << ",\"inputStreamRouteObserved\":" << (mInputStream && mInputStream->getDeviceId() >= 0 ? "true" : "false")
            << ",\"outputStreamFormatCode\":" << (mOutputStream ? static_cast<int>(mOutputStream->getFormat()) : -1)
            << ",\"inputStreamFormatCode\":" << (mInputStream ? static_cast<int>(mInputStream->getFormat()) : -1)
            << ",\"inputFramesPerBurst\":" << (mInputStream ? mInputStream->getFramesPerBurst() : 0)
            << ",\"inputBufferSizeFrames\":" << (mInputStream ? mInputStream->getBufferSizeInFrames() : 0)
            << ",\"inputBufferCapacityFrames\":" << (mInputStream ? mInputStream->getBufferCapacityInFrames() : 0)
            << ",\"outputXRunCount\":" << xRunCountJson(mOutputStream)
            << ",\"inputXRunCount\":" << xRunCountJson(mInputStream)
            << ",\"outputXRunSupported\":" << (mOutputStream && mOutputStream->isXRunCountSupported() ? "true" : "false")
            << ",\"inputXRunSupported\":" << (mInputStream && mInputStream->isXRunCountSupported() ? "true" : "false")
            << ",\"framesPerBurst\":" << (mOutputStream ? mOutputStream->getFramesPerBurst() : 0)
            << ",\"bufferSizeFrames\":" << (mOutputStream ? mOutputStream->getBufferSizeInFrames() : 0)
            << ",\"bufferCapacityFrames\":" << (mOutputStream ? mOutputStream->getBufferCapacityInFrames() : 0)
            << ",\"actualBackend\":\"" << backendName(mOutputStream) << "\""
            << ",\"inputBackend\":\"" << backendName(mInputStream) << "\""
            << ",\"sharingMode\":\"" << sharingName(mOutputStream) << "\""
            << ",\"callbacks\":" << mCallbackCount.load()
            << ",\"callbackDurationHistogramUs\":[\"<=100\",\"<=250\",\"<=500\",\"<=1000\",\"<=2000\",\"<=5000\",\"<=10000\",\">10000\"]"
            << ",\"callbackDurationBuckets\":[" << mCallbackDurationBuckets[0].load() << "," << mCallbackDurationBuckets[1].load() << "," << mCallbackDurationBuckets[2].load() << "," << mCallbackDurationBuckets[3].load() << "," << mCallbackDurationBuckets[4].load() << "," << mCallbackDurationBuckets[5].load() << "," << mCallbackDurationBuckets[6].load() << "," << mCallbackDurationBuckets[7].load() << "]"
            << ",\"callbackDurationMaxUs\":" << mCallbackDurationMaxUs.load()
            << ",\"callbackDurationPercentilesApproxUs\":{\"p50\":" << percentileUpperBound(0.50)
            << ",\"p95\":" << percentileUpperBound(0.95) << ",\"p99\":" << percentileUpperBound(0.99) << "}"
            << ",\"capturedFrames\":" << mCapturedFrames.load()
            << ",\"playedFrames\":" << mPlayedFrames.load()
            << ",\"playbackArmed\":" << (mPlaybackArmed.load() ? "true" : "false")
            << ",\"playbackStartCaptureFrame\":" << mPlaybackStartCaptureFrame.load()
            << ",\"captureDroppedFrames\":" << (mDiagnosticMode.load() ? "null" : std::to_string(mCaptureDropped.load()))
            << ",\"playbackUnderrunSamples\":" << (mDiagnosticMode.load() ? "null" : std::to_string(mPlaybackUnderrun.load()))
            << ",\"playbackQueueSamples\":" << (mDiagnosticMode.load() ? "null" : std::to_string(mPlaybackRing.availableToRead()))
            << ",\"captureQueueSamples\":" << (mDiagnosticMode.load() ? "null" : std::to_string(mCaptureRing.availableToRead()))
            << ",\"lastError\":" << mLastError.load();
        appendHardwareTimestampJson(out, "input", mInputStream);
        appendHardwareTimestampJson(out, "output", mOutputStream);
        out << "}";
        return out.str();
    }

private:
    static bool waitUntilStopped(const std::shared_ptr<oboe::AudioStream> &stream) {
        if (!stream) return true;
        oboe::StreamState state = stream->getState();
        for (int attempt = 0; attempt < 4 && state == oboe::StreamState::Stopping; ++attempt) {
            oboe::StreamState nextState = oboe::StreamState::Uninitialized;
            const auto waitResult = stream->waitForStateChange(
                state, &nextState, 500'000'000LL);
            if (waitResult != oboe::Result::OK) break;
            state = nextState;
        }
        return state == oboe::StreamState::Stopped;
    }

    static std::string xRunCountJson(const std::shared_ptr<oboe::AudioStream> &stream) {
        if (!stream || !stream->isXRunCountSupported()) return "null";
        const auto result = stream->getXRunCount();
        return result ? std::to_string(result.value()) : "null";
    }

    static void appendHardwareTimestampJson(
            std::ostringstream &out,
            const char *prefix,
            const std::shared_ptr<oboe::AudioStream> &stream) {
        const auto timestamp = stream
            ? stream->getTimestamp(CLOCK_MONOTONIC)
            : oboe::ResultWithValue<oboe::FrameTimestamp>(oboe::Result::ErrorClosed);
        out << ",\"" << prefix << "HardwareTimestampAvailable\":"
            << (timestamp ? "true" : "false")
            << ",\"" << prefix << "HardwareTimestampResultCode\":"
            << static_cast<int>(timestamp.error());
        if (timestamp) {
            const auto value = timestamp.value();
            out << ",\"" << prefix << "HardwareFramePosition\":" << value.position
                << ",\"" << prefix << "HardwareTimestampMonotonicNs\":" << value.timestamp;
        } else {
            out << ",\"" << prefix << "HardwareFramePosition\":null"
                << ",\"" << prefix << "HardwareTimestampMonotonicNs\":null";
        }
    }

    void recordCallbackDuration(uint64_t durationUs) noexcept {
        constexpr uint64_t bounds[] = {100, 250, 500, 1000, 2000, 5000, 10000};
        size_t bucket = 0;
        while (bucket < 7 && durationUs > bounds[bucket]) ++bucket;
        mCallbackDurationBuckets[bucket].fetch_add(1, std::memory_order_relaxed);
        uint64_t observed = mCallbackDurationMaxUs.load(std::memory_order_relaxed);
        while (durationUs > observed && !mCallbackDurationMaxUs.compare_exchange_weak(observed, durationUs, std::memory_order_relaxed)) {}
    }
    uint64_t percentileUpperBound(double percentile) const {
        const uint64_t total = mCallbackCount.load(std::memory_order_relaxed);
        if (total == 0) return 0;
        const uint64_t target = static_cast<uint64_t>(total * percentile + 0.999);
        constexpr uint64_t bounds[] = {100, 250, 500, 1000, 2000, 5000, 10000};
        uint64_t cumulative = 0;
        for (size_t i = 0; i < 8; ++i) {
            cumulative += mCallbackDurationBuckets[i].load(std::memory_order_relaxed);
            if (cumulative >= target) return i < 7 ? bounds[i] : mCallbackDurationMaxUs.load();
        }
        return mCallbackDurationMaxUs.load();
    }
    oboe::Result openStreamsLocked(oboe::SharingMode sharingMode) {
        oboe::AudioStreamBuilder outputBuilder;
        outputBuilder.setDirection(oboe::Direction::Output)
            ->setAudioApi(oboe::AudioApi::Unspecified)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(sharingMode)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(kOutputChannels)
            ->setSampleRate(kRequestedSampleRate)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(this)
            ->setErrorCallback(&mErrorCallback);
        auto result = outputBuilder.openStream(mOutputStream);
        if (result != oboe::Result::OK) return result;

        oboe::AudioStreamBuilder inputBuilder;
        inputBuilder.setDirection(oboe::Direction::Input)
            ->setAudioApi(oboe::AudioApi::Unspecified)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(sharingMode)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(kInputChannels)
            ->setSampleRate(mOutputStream->getSampleRate())
            ->setBufferCapacityInFrames(mOutputStream->getBufferCapacityInFrames() * 2);
        result = inputBuilder.openStream(mInputStream);
        if (result != oboe::Result::OK) return result;
        return oboe::Result::OK;
    }

    void closeStreamsLocked() {
        if (mOutputStream) {
            if (mOutputStream->getState() == oboe::StreamState::Started) {
                (void) mOutputStream->requestStop();
            }
            (void) mOutputStream->close();
            mOutputStream.reset();
        }
        if (mInputStream) {
            if (mInputStream->getState() == oboe::StreamState::Started) {
                (void) mInputStream->requestStop();
            }
            (void) mInputStream->close();
            mInputStream.reset();
        }
    }

    static const char *backendName(const std::shared_ptr<oboe::AudioStream> &stream) {
        if (!stream) return "CLOSED";
        switch (stream->getAudioApi()) {
            case oboe::AudioApi::AAudio: return "AAUDIO";
            case oboe::AudioApi::OpenSLES: return "OPENSL_ES";
            default: return "UNSPECIFIED";
        }
    }

    static const char *sharingName(const std::shared_ptr<oboe::AudioStream> &stream) {
        if (!stream) return "CLOSED";
        return stream->getSharingMode() == oboe::SharingMode::Exclusive
            ? "EXCLUSIVE" : "SHARED";
    }

    std::mutex mLifecycleMutex;
    std::shared_ptr<oboe::AudioStream> mInputStream;
    std::shared_ptr<oboe::AudioStream> mOutputStream;
    FloatSpscRing mCaptureRing;
    FloatSpscRing mPlaybackRing;
    StreamErrorCallback mErrorCallback;
    std::atomic<bool> mRunning{false};
    std::atomic<bool> mMonitoring{false};
    std::atomic<bool> mDiagnosticMode{false};
    std::atomic<bool> mPlaybackSessionPrepared{false};
    std::atomic<bool> mPlaybackArmed{false};
    std::atomic<int64_t> mPlaybackStartCaptureFrame{-1};
    std::atomic<bool> mStreamSnapshotCapturedBeforeClose{false};
    bool mOutputStopped{false};
    bool mInputStopped{false};
    std::atomic<float> mMonitorGain{0.8f};
    std::string mLastDiagnostics;
    std::atomic<int32_t> mLastError{0};
    std::atomic<uint64_t> mCallbackCount{0};
    std::atomic<uint64_t> mCapturedFrames{0};
    std::atomic<uint64_t> mPlayedFrames{0};
    std::atomic<uint64_t> mCaptureDropped{0};
    std::atomic<uint64_t> mPlaybackUnderrun{0};
    std::atomic<uint64_t> mCallbackDurationBuckets[8]{};
    std::atomic<uint64_t> mCallbackDurationMaxUs{0};
};

void StreamErrorCallback::onErrorAfterClose(
        oboe::AudioStream * /*stream*/, oboe::Result error) {
    mEngine->onOutputErrorAfterClose(error);
}

AudioEngine *fromHandle(jlong handle) {
    return reinterpret_cast<AudioEngine *>(static_cast<intptr_t>(handle));
}
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_audio_AudioEngine_nativeCreate(JNIEnv *, jobject) {
    auto *engine = new AudioEngine();
    return static_cast<jlong>(reinterpret_cast<intptr_t>(engine));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_audio_AudioEngine_nativeStart(JNIEnv *, jobject, jlong handle) {
    auto *engine = fromHandle(handle);
    return engine == nullptr ? static_cast<jint>(oboe::Result::ErrorNull) : static_cast<jint>(engine->start());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_audio_AudioEngine_nativeStop(JNIEnv *, jobject, jlong handle) {
    auto *engine = fromHandle(handle);
    return engine == nullptr ? static_cast<jint>(oboe::Result::ErrorNull) : static_cast<jint>(engine->stop());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_audio_AudioEngine_nativePreparePlaybackSession(
        JNIEnv *, jobject, jlong handle) {
    auto *engine = fromHandle(handle);
    return engine == nullptr ? static_cast<jint>(oboe::Result::ErrorNull)
                             : static_cast<jint>(engine->preparePlaybackSession());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_audio_AudioEngine_nativeArmPlayback(
        JNIEnv *, jobject, jlong handle, jint minimumBufferedSamples) {
    auto *engine = fromHandle(handle);
    if (engine == nullptr || minimumBufferedSamples <= 0 ||
        (minimumBufferedSamples & 1) != 0) return JNI_FALSE;
    return engine->armPlayback(static_cast<uint32_t>(minimumBufferedSamples))
        ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_audio_AudioEngine_nativeSetMonitoring(
        JNIEnv *, jobject, jlong handle, jboolean enabled) {
    if (auto *engine = fromHandle(handle)) engine->setMonitoring(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_audio_AudioEngine_nativeSetDiagnosticMode(
        JNIEnv *, jobject, jlong handle, jboolean enabled) {
    if (auto *engine = fromHandle(handle)) engine->setDiagnosticMode(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_audio_AudioEngine_nativeReadCapturedPcm(
        JNIEnv *env, jobject, jlong handle, jobject destination, jint maxSamples) {
    auto *engine = fromHandle(handle);
    auto *address = static_cast<float *>(env->GetDirectBufferAddress(destination));
    const jlong capacity = env->GetDirectBufferCapacity(destination);
    if (engine == nullptr || address == nullptr || maxSamples < 0 || capacity < maxSamples) return -1;
    return static_cast<jint>(engine->readCaptured(address, static_cast<uint32_t>(maxSamples)));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_audio_AudioEngine_nativeQueuePlaybackPcm(
        JNIEnv *env, jobject, jlong handle, jobject source, jint samples) {
    auto *engine = fromHandle(handle);
    auto *address = static_cast<const float *>(env->GetDirectBufferAddress(source));
    const jlong capacity = env->GetDirectBufferCapacity(source);
    if (engine == nullptr || address == nullptr || samples < 0 || capacity < samples ||
        (samples & 1) != 0) return -1;
    return static_cast<jint>(engine->queuePlayback(address, static_cast<uint32_t>(samples)));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_audio_AudioEngine_nativeDiagnostics(
        JNIEnv *env, jobject, jlong handle) {
    auto *engine = fromHandle(handle);
    const std::string value = engine == nullptr ? "{}" : engine->diagnostics();
    return env->NewStringUTF(value.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_audio_AudioEngine_nativeDestroy(JNIEnv *, jobject, jlong handle) {
    delete fromHandle(handle);
}
