# AGENTS.md

Track progress in `PROGRESS.md`,not in your head. Update it when a phase starts and when it finishes.Use `PROGRESS.md` as your persistent memory to document the current plan, the current work step, what has been completed, and any issues.`PROGRESS.md` is going to be used as the persistent memory for this project and is also used by CLAUDE CODE.

## Skill, Plugin & Workflow Selection

Before starting any task, **actively evaluate which available skills, plugins, tools, MCP servers, subagents, and predefined workflows are relevant to the current task**. Inspect their descriptions when necessary and load/use the most appropriate ones **before beginning the actual work**. Do not rely only on tools already in context. Re-evaluate your selection whenever the task changes, becomes blocked, or a specialized capability could improve correctness, efficiency, or quality.

**Rule:** If a relevant skill, plugin, tool, or workflow exists, prefer using it over improvising an equivalent process yourself.
Do not load everything blindly. Select the smallest set of relevant capabilities that best fits the task.

## Quick Orientation

- **Authoritative Spec**: [`PROJECT.md`](PROJECT.md) is the absolute source of truth (§31). Always follow its architectural and platform requirements.
- **Feature Map**: [`ROADMAP.md`](ROADMAP.md) holds the architecture map, component overview and hardware status. The session handoff is the Hub `PROGRESS.md` (see "Project Hub handoffs").
- **Agent Guidelines**: [`CLAUDE.md`](CLAUDE.md) contains detailed development rules, coding standards, and commands.

## Current Project State

- **Milestones 0–7 + Expressive UX, Pop-up & Performance/Battery Optimization**: Fully implemented and hardware-verified on physical **Pixel 9 Pro XL** with **AirPods 4** (MVP, Settings, 50Hz Spatial IMU stream with lifecycle auto-stop, Head Gestures Call Controls, Find My Audio Chime, Battery Pop-up with foreground suppression, Home-Screen Battery Widget with R8 Proguard rules, Last-Known Case Battery Preservation, Dynamic Generation Icons, Link-Aware Bluetooth Lifecycle, Zero-Allocation Drawing, and Deferred RenderNode State Reads).
- **0.2.0-alpha** (GitHub release 2026-12-17): Live Update battery notification (status-bar chip), battery pop-up with background blur, selectable duration and an AGSL AirPods 4 model, new app icon, compileSdk 37.2. The release APK/AAB is only publishable when signed with the release key (see `CLAUDE.md`); without it Gradle silently uses the debug key.

## Core Rules

1. **Layered Architecture (§11)**:
   `Bluetooth/CDM APIs → Transport → Protocol/Codec → Capability Resolver → Repository → StateFlow (AirPodsState) → UI/Widgets/QuickSettings/Notifications`
2. **Single State Source (§10)**: All UI surfaces (Compose, Glance widgets, Quick Settings, Notifications) observe `AirPodsRepository.state` (`AirPodsState`). Never create secondary state holders.
3. **Capability-Driven UI (§9, §2.6)**: UI strictly renders capabilities. Unsupported features must be hidden or disabled with an honest explanation; never display fake or untested controls.
4. **Event-Driven Lifecycle (§13.4, §14)**: Rely on `CompanionDeviceService` presence events and AAP packets. No continuous BLE scanning or permanent wake locks. Active ACL link checks (`isDeviceAclConnected`) prevent spurious socket timeouts when AirPods are closed in their case.
5. **Gating Rules**:
   - **M3 (Write Controls / ANC / Transparency)** is strictly gated. Do not implement or send write commands without explicit user instruction and real hardware validation (§33).
   - **Tier B Transport**: Uses classic L2CAP socket reflection via `HiddenApiBypass` on PSM `0x1001` ([ADR-0001](docs/adr/0001-tier-b-hidden-l2cap-socket.md)).
   - **AAP Handshake**: The `delay(200)` between initial packets in `AapSession.start()` is load-bearing.
6. **Efficiency & Simplicity (Ponytail Principle)**: Keep changes minimal, maintain the single `app` module structure, avoid speculative abstractions, and verify with tests and lint.
7. **Performance & Zero-Allocation UI**: Continuous animations MUST defer state reads to `Modifier.graphicsLayer { ... }` lambdas. Draw loops (`Canvas`, `DrawScope`) MUST NOT instantiate `Path`, array, or `Rect` allocations per frame. Background StateFlow observers MUST use `distinctUntilChanged` before invoking system IPC.

## Verification Commands

```bash
./gradlew :app:assembleDebug          # Build debug APK
./gradlew :app:testDebugUnitTest      # JVM unit tests (103 tests)
./gradlew :app:lintDebug              # Android Lint (0 errors)
./gradlew :app:bundleRelease          # Release AAB bundle (R8 minified)
```

## Project Hub handoffs

Follow the `project-hub` skill, section "When to record a session": session, tasks, `## Handoff` in `PROGRESS.md`, `ph session finish`.

This repository is public: `PROGRESS.md` lives only in Project Hub and is never committed. Read it with `ph doc get <repoId>` and save the whole file with `ph doc save <repoId> --content-file <file|-> --rev <n>` (`repoId`: `ph context androidpods` → `latestHandoffs`). Wherever this file says `PROGRESS.md`, that Hub copy is meant; a `PROGRESS.md` left in the checkout is outdated. It replaces `ROADMAP.md` as the session handoff; `ROADMAP.md` stays the feature and architecture map.
