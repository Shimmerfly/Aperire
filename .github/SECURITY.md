# Security Policy

## Supported Versions

Security fixes are provided for the latest public release on GitHub Releases.

| Version | Supported |
| :--- | :--- |
| Latest release (`0.1.x`) | Yes |
| Older releases | No |

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub issues.

Use GitHub's private reporting channel instead:
- [Report a vulnerability via GitHub Security Advisories](https://github.com/sayakaho/Aperire/security/advisories/new)

When reporting an issue, please include:
- The affected Aperire version and Android OS version.
- A clear description of the vulnerability and its potential impact.
- Reproduction steps, proof-of-concept inputs, or relevant logs (redacting personal tokens or credentials).

## Scope

Security reports are particularly welcome for:
- Untrusted e-book parsing (`EPUB`, `MOBI`, `AZW3`, `AZW`, `FB2`, `TXT`), remote HTML sanitization, and WebView rendering isolation (`https://reader.aperire.local/`).
- Extension engine QuickJS sandbox execution, HTTPS/SSRF repository URL validation, domain whitelist enforcement (`ExtensionHttpBridge`), mandatory SHA-256 integrity verification, domain-expansion confirmation, and WebView login session cookie isolation.
- Local credential and session storage (`Android Keystore` AES-GCM) and SAF file sandboxing.
- Cloud sync and transfer clients (Google Drive, OneDrive, WebDAV, and S3-compatible storage).
