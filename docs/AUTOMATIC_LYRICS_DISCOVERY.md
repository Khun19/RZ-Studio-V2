# Automatic Lyrics Discovery — Implementation Plan

## Product behavior
When a user imports a local audio file, RZ Studio attempts a background lyrics lookup. A matching timestamped LRC result is preferred and is rendered through the existing karaoke lyric timeline. Manual LRC/TXT import remains a fallback.

## Current implementation in this branch
- M1 import-to-display flow: importing a local audio file clears placeholder/demo lyrics, shows an explicit searching state, and displays provider-matched lyrics as soon as parsing succeeds. The UI distinguishes synced results, unsynced/plain-text results, no match, and lookup errors. It never presents fabricated placeholder lines as the imported song's lyrics.
- LRCLIB public search API client using Android `HttpURLConnection`; no API key is embedded.
- Search by track title, with optional artist and duration-aware candidate scoring.
- Automatic lookup starts after local audio import.
- Synced lyrics are parsed by the existing LRC parser and displayed with supplied timestamps.
- Plain lyrics can be retrieved and displayed with provisional duration-based timing. This is explicitly labelled provisional and is not verified synchronization.
- Lookup failure, no match, or malformed lyrics leaves manual import available.
- Network calls run on `Dispatchers.IO` with finite connection/read timeouts.
- Successful lyrics results are cached locally for 30 days using normalized title, artist, and a 10-second duration bucket; cache entries retain the provider label and fetch timestamp.
- Cache data contains lyrics metadata/text only; source audio is not cached or uploaded by this feature.
- New imports, demo-song selections, permitted-stream changes, manual lyric imports, and cover-version restores invalidate the previous lookup generation. Cancellation is propagated rather than being converted into a no-match result, preventing stale requests from overwriting a newer selection.
- Users can edit the currently displayed lyric line. Corrections are re-tokenized for Myanmar syllable display and explicitly lose any prior AI-verified flag; editing text does not change timestamps. Corrections are persisted locally per normalized track title/artist and reapplied to matching timestamped lines when that track's lyrics are loaded again. This does not change the underlying LRC timestamps or prove singing-aware alignment.
- Users can clear all locally cached lyrics metadata from the lyrics panel. The action does not delete source audio or the currently displayed lyric text.

## Important limitations / trust boundaries
- Provider coverage is not complete. A no-result response is normal and must not be treated as an application failure.
- A title-only match can be ambiguous. The implementation rejects low-scoring title matches; artist and duration metadata improve matching when available.
- Provider lyrics may be inaccurate, incomplete, or unavailable for copyrighted songs. Imported provider text is not certified as correct.
- **Plain-text automatic timing is not solved by evenly distributing lines.** The current provisional timing is a temporary display fallback only; it is not Karaoke-grade synchronization.
- Accurate TXT alignment requires a dedicated forced-alignment / speech-recognition pipeline that supports singing and Myanmar language. That engine is not implemented in this branch and must not be advertised as complete.
- No audio is uploaded to LRCLIB; only metadata search terms are sent.
- Do not scrape streaming services or bypass source-app restrictions.

## Next engineering stages
1. Complete M1 end-to-end validation on a real imported track, including UI state transitions, LRCLIB match accuracy, no-match/error behavior, and API31 device visibility.
2. Add a second permitted lyrics provider behind the same `LyricsProvider` interface, subject to terms and privacy review.
3. Implement a real singing-aware Myanmar forced-alignment engine, benchmarked against manually timed reference tracks.
4. Validate lyric correction and cache-clear controls with UI/instrumentation tests and API31 device checks.
5. Add API31 Redmi physical acceptance: imported track → lookup → correct song match → timestamped karaoke display → offline cache replay.

## Acceptance criteria
- Exact title/artist/duration matches rank ahead of unrelated results.
- Synced LRC timestamps are preserved.
- Plain lyrics are never labelled synced or verified.
- Network errors and no-match results do not crash import or replace existing valid lyrics.
- CI unit tests pass before APK artifact is considered buildable.
- UI state transitions are observable: import immediately shows SEARCHING; a successful provider response replaces the empty state with actual parsed lyrics and FOUND_SYNCED or FOUND_UNSYNCED; no-result and errors show distinct fallback messages.
- Physical device acceptance remains NOT_RUN until tested on the target Redmi device.
