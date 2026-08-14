# Falak HR Mobile — Portfolio Profile

## One-line description

An Android employee self-service client built with Kotlin and Jetpack Compose, integrating HR workflows, typed API contracts, local caching, synchronization-oriented state, and event-driven notifications.

## Employer-facing description

Falak HR Mobile demonstrates the design of an enterprise Android client that connects employees and managers with HR operations through a state-driven Compose interface. The project combines Retrofit/Moshi networking, Room-backed local state, Kotlin coroutines and StateFlow, workflow-oriented request models, runtime backend configuration, and SignalR event wiring for notifications and status updates. The public copy is sanitized and contains synthetic/configuration-only material rather than employee or production data.

## Résumé bullets

- Designed an Android employee self-service client with Jetpack Compose, Material 3, ViewModel, and StateFlow-based UI state management.
- Implemented typed Retrofit/Moshi API contracts covering authentication, employee profiles, attendance, leave balances, workflow requests, approvals, notifications, conversations, and HR records.
- Structured a repository boundary that coordinates remote API calls, Room-backed local state, connection status, pending synchronization, and session configuration.
- Integrated Kotlin Coroutines, OkHttp, and SignalR event handling to support asynchronous data loading and notification-oriented updates.
- Added mobile-oriented concerns such as runtime backend configuration, offline-aware request models, theme persistence, localization support, and unit/UI/screenshot test sources.

## Skills evidence matrix

| Skill | Evidence in the project | Confidence |
|---|---|---|
| Kotlin Android development | Kotlin source, Gradle Kotlin DSL, Android application module, lifecycle-aware components | Strong |
| Jetpack Compose | Large Compose UI surface, Material 3 components, navigation, dialogs, theme system | Strong |
| State management | ViewModel, `StateFlow`, `MutableStateFlow`, coroutine scopes, repository observables | Strong |
| API integration | Retrofit interfaces, Moshi annotations, OkHttp client/interceptors, typed DTOs | Strong |
| Local persistence | Room database and cached domain entities used through the repository | Strong |
| Asynchronous programming | Kotlin Coroutines, background synchronization, event collection, loading/error state | Strong |
| Real-time client events | SignalR connection and notification/workflow event flows | Medium to strong |
| Enterprise workflow modeling | Approval requests, leave workflows, status values, notifications, employee identity | Strong |
| Offline synchronization | Offline flags, cached values, pending queues, synchronization-oriented repository methods | Medium; validate against the backend before claiming production guarantees |
| Security | Token/session models and configuration boundaries are present; production hardening remains backend-dependent | Medium |
| Testing | Unit, instrumentation, Compose, Robolectric, and screenshot-oriented test sources | Medium; run the Android toolchain before claiming full passing coverage |

## Interview talking points

### Why use a repository boundary?

The repository keeps Compose screens and ViewModels from directly owning transport and persistence details. It provides one place to coordinate API calls, cached state, session information, loading behavior, and synchronization decisions.

### How does the client approach intermittent connectivity?

The client keeps local state through Room and models offline or pending operations explicitly. The UI can continue to expose cached information while a synchronization attempt is made. Production behavior still depends on backend idempotency, conflict handling, and a well-defined retry policy.

### Why use typed DTOs with Moshi?

The HR API contains a broad set of payloads and naming conventions. Typed DTOs make the contract visible in code, reduce repeated parsing logic, and let the repository translate transport responses into UI-facing state.

### What would be improved before production?

I would complete a security review of token storage, add certificate/network policy appropriate to the deployment, formalize retry and conflict semantics, move sensitive configuration out of user-editable preferences where appropriate, expand test coverage around synchronization failures, and validate every endpoint against a versioned backend contract.

### What should not be claimed from this repository alone?

The public code does not by itself prove production uptime, real user adoption, backend security, or successful synchronization against a live HR installation. Those claims require operational evidence outside this portfolio copy.

## Recommended positioning

Use this project primarily for **Android Developer**, **Kotlin Developer**, **Mobile Engineer**, or **Enterprise App Developer** applications. Emphasize the architecture and integration work rather than claiming that the public repository contains a complete production HR platform.
