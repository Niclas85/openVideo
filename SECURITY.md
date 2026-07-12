# Security Policy

## Reporting a vulnerability

Please do not open a public issue for sensitive security problems.

Use GitHub private vulnerability reporting if it is enabled for the repository. If it is not enabled, contact the maintainer through the GitHub profile and include:

- A short description of the issue.
- Steps to reproduce.
- Affected version or commit.
- Whether user media, exported files or local project data can be exposed.

## Scope

Security-sensitive areas include:

- Media import and exported file sharing.
- FileProvider configuration and temporary files.
- Backup and data extraction rules.
- Dependencies that process untrusted media.
- Any future network, cloud, analytics or account features.

## Current privacy/security posture

The current Android manifest does not request Internet access. The project also does not include analytics or advertising SDKs. This should be preserved unless a future change has a clear user benefit and explicit documentation.
