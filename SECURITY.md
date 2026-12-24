# Security Policy

## Supported versions

RZ Studio V2 is under active development. Until a stable release policy is published, security fixes are considered for the current default branch.

## Reporting a vulnerability

Do not disclose suspected vulnerabilities in a public issue or pull request.

Use GitHub's **Report a vulnerability** feature on this repository when it is available. If private vulnerability reporting is not enabled, contact the repository owner privately through a verified contact channel listed on the owner's GitHub profile.

Include a concise description and potential impact, affected commit/component, safe reproduction steps, and suggested mitigation if known.

Do not include live credentials, API keys, signing material, personal data, or real account tokens.

## Security expectations

- Keep credentials out of source control and build artifacts.
- Treat API keys embedded in an APK as extractable.
- Redact tokens and sensitive content from logs.
- Obtain clear user action/consent before sending user content to external services.
- Validate imported files and avoid trusting untrusted metadata or file paths.
