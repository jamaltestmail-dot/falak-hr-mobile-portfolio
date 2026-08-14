# Security and Privacy Boundary

This repository is a public portfolio copy of a private Android HR client. It is intended for technical review and professional evaluation, not for connecting to production HR systems.

The public copy excludes generated APK files, debug and release keystores, base64-encoded signing material, `.env` files, employee records, access tokens, passwords, and private operational configuration. Any local development configuration must be supplied through an ignored `.env` file or environment variables.

The application handles sensitive HR concepts such as employee identity, attendance, leave, payroll-related data, profile information, notifications, and workflow approvals. A production deployment must use a trusted backend, TLS, secure token storage, short-lived access tokens, refresh-token rotation, appropriate device controls, privacy reviews, and server-side authorization. UI route visibility must never be treated as a substitute for backend authorization.

If a secret or personal record is ever committed accidentally, revoke or rotate it immediately, remove it from the public working tree and Git history, and report the incident to the repository owner. Do not open an issue containing the secret or personal data.
