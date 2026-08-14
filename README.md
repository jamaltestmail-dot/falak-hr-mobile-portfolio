# Falak HR Mobile — Android Portfolio Showcase

> **Portfolio showcase for an Android HR self-service client.** This repository is a sanitized presentation copy of a private mobile application. It contains no production credentials, employee records, signing keys, or generated APK artifacts.

## Project summary

Falak HR Mobile is an Android employee self-service client designed to connect employees and managers with HR workflows through a mobile-first interface. The application demonstrates how an enterprise mobile client can combine authentication, employee data, attendance, leave requests, approvals, notifications, conversations, and local persistence behind a coherent Compose UI.

The project is particularly relevant to **Android/Kotlin and mobile application roles** because it demonstrates client-side architecture, API integration, state-driven UI, local caching, connection recovery, and preparation for real-time events.

## Demonstrated capabilities

| Area | Demonstrated capability |
|---|---|
| Authentication | Login data models, access/refresh token handling, biometric-login contract, session state, and logout flow |
| Employee self-service | Profile, leave balances, leave requests, shift information, payslip, asset, performance, and task data contracts |
| Attendance | Punch request model with timestamps, coordinates, device information, and offline flag |
| Workflow | Pending approvals, request tracking, status updates, and approval-oriented notifications |
| Communication | Conversation loading, message sending, and SignalR-based notification/event wiring |
| Offline-aware client | Room-backed local data, cached entities, pending queues, and synchronization-oriented repository methods |
| Configuration | Runtime backend/environment configuration stored locally rather than hard-coded in the UI |
| UI system | Jetpack Compose, Material 3, theme switching, localization support, navigation, dialogs, and reusable state-driven screens |
| Networking | Retrofit, Moshi, OkHttp interceptors, structured DTOs, and centralized API service access |

## Architecture overview

The application follows a layered client architecture:

```text
Compose UI
    ↓
ViewModel + StateFlow
    ↓
Repository / synchronization boundary
    ├── Retrofit + Moshi + OkHttp → HR API
    ├── SignalR client → notifications and workflow events
    └── Room database → local cache and offline-oriented state
```

The main screen model is coordinated by a ViewModel. The repository acts as the boundary between UI state, network calls, local persistence, and session/configuration concerns. This keeps the UI from directly owning transport or storage details and makes the main flows easier to test and evolve.

## Technical stack

- Kotlin.
- Jetpack Compose and Material 3.
- AndroidX Lifecycle, Navigation, Room, DataStore/Preferences, and ViewModel.
- Retrofit, OkHttp, Moshi, and Kotlin Coroutines.
- SignalR client integration for event-oriented updates.
- Robolectric, Compose UI tests, and Roborazzi-oriented screenshot testing.
- Gradle Kotlin DSL and the Android Secrets Gradle Plugin.

## Engineering highlights

The strongest engineering aspects of this project are the separation between UI state and data access, the use of typed request/response models for a large HR API surface, the combination of remote data with Room-backed local state, and the explicit treatment of connection and synchronization status. The code also models enterprise concerns such as tenant-aware configuration, employee identity, workflow status, approvals, notifications, and audit-oriented API logs.

The client is designed to tolerate API failures and continue showing local state where possible. This is an important mobile concern, but the exact production guarantees depend on the backend contract, authentication policy, and the deployment environment connected at runtime.

## Local setup

Prerequisites:

- Android Studio with a compatible Android SDK.
- JDK 11 or the version required by the installed Android Gradle Plugin.
- An emulator or Android device.
- Access to a compatible HR API if network-backed flows are to be exercised.

```bash
cp .env.example .env
# Add development-only values locally. Never commit .env.
```

Open the project in Android Studio, allow Gradle synchronization to complete, and run the debug variant on an emulator or device. The visible demo shortcuts only prefill illustrative usernames; this public copy does not include working passwords or production accounts. Release signing values must be supplied through environment variables or a local keystore that is never committed.

## Verification

This public copy is prepared for code review and portfolio evaluation. Android build execution requires Android Studio/SDK tooling and a Gradle wrapper or compatible local Gradle installation. If those tools are unavailable in the evaluation environment, review the source-level tests and run the build from Android Studio before production use.

The project includes unit, instrumentation, Compose, and screenshot-oriented test sources. A successful local build does not by itself prove backend compatibility or production readiness; those require a compatible API, valid development configuration, secure authentication, and representative test data.

## Security and privacy boundary

This repository is intentionally a sanitized showcase. It excludes APK outputs, debug/release keystores, base64-encoded key material, `.env` files, employee data, and production endpoints that are not required for understanding the code. See [`SECURITY.md`](SECURITY.md) for the public-repository security boundary.

## Portfolio positioning

This project supports applications for Android Developer, Kotlin Developer, Mobile Engineer, and Mobile Full-Stack Engineer roles. The most defensible skills to discuss are Compose UI architecture, Kotlin coroutines and StateFlow, Retrofit/Moshi integration, Room caching, mobile synchronization, enterprise workflow modeling, and real-time event handling.

For résumé bullets, interview preparation, and a skills evidence matrix, see [`PORTFOLIO_PROFILE.md`](PORTFOLIO_PROFILE.md).

## License and usage

No open-source license is granted by this portfolio copy. The source is shared for professional evaluation and portfolio presentation only. Reuse, redistribution, or commercial deployment requires permission from the rights holder.
