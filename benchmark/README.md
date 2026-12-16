# Settings Transition Macrobenchmark & Perfetto Profiling Guide

This module measures on-device frame timing and captures Perfetto traces for Home-to-Settings navigation and immediate Settings scrolling **before any production UI changes**.

## Scenarios

All three scenarios run against the minified, non-debuggable `:app` `benchmark` build type (`app/build.gradle.kts`) with identical `CompilationMode.Partial()`, `FrameTimingMetric()`, and fixed scroll coordinates (`50%` X, `72% -> 25%` Y, `24` swipe steps).

| Scenario | Test Methods | Flow | Settle Wait |
| :--- | :--- | :--- | :--- |
| **Scenario A** — Rapid Home <-> Settings switching | `rapidHomeSettingsSwitchFirstVisit` (fresh process)<br>`rapidHomeSettingsSwitchWarmed` (`StartupMode.WARM`) | `Home -> Settings -> Home -> Settings` via floating pill without `waitForIdle()` between taps (`ScenarioA:RapidHomeSettingsSwitch`) | `0 ms` |
| **Scenario B** — Immediate Settings scroll | `immediateSettingsScrollFirstVisit` (fresh process)<br>`immediateSettingsScrollWarmed` (`StartupMode.WARM`) | Tap Settings without `waitForIdle()`, immediately execute fixed vertical scroll gesture (`ScenarioB:TapSettingsAndImmediateScroll`) | `0 ms` |
| **Scenario C** — Delayed Settings scroll control | `delayedSettingsScrollFirstVisit` (fresh process)<br>`delayedSettingsScrollWarmed` (`StartupMode.WARM`) | Open Settings, wait `2500 ms` in `setupBlock`, then measure identical vertical scroll gesture (`ScenarioC:DelayedScroll`) | `2500 ms` |

## Running on a Device

Prefer a **physical Pixel** device (e.g., Pixel 9 Pro XL). If no physical device is attached, label emulator runs clearly in the report below and keep display refresh rate, build type, `CompilationMode`, and gesture parameters identical across all three scenarios.

```bash
# 1. Verify attached device
adb devices -l

# 2. Run Scenarios A, B, and C (first-visit and warmed-visit)
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.androidpods.benchmark.AndroidpodsMacrobenchmark#rapidHomeSettingsSwitchFirstVisit,dev.androidpods.benchmark.AndroidpodsMacrobenchmark#rapidHomeSettingsSwitchWarmed,dev.androidpods.benchmark.AndroidpodsMacrobenchmark#immediateSettingsScrollFirstVisit,dev.androidpods.benchmark.AndroidpodsMacrobenchmark#immediateSettingsScrollWarmed,dev.androidpods.benchmark.AndroidpodsMacrobenchmark#delayedSettingsScrollFirstVisit,dev.androidpods.benchmark.AndroidpodsMacrobenchmark#delayedSettingsScrollWarmed

# 3. Inspect structured run metadata (hardwareClass, manufacturer, model, android, sdk, build, refreshRateHz, compilationMode, buildType, scroll parameters)
adb logcat -d -s AndroidpodsBenchmark:I | grep metadata
```

Macrobenchmark writes JSON metrics (`benchmarkData.json`) and per-iteration `.perfetto-trace` files under:
`benchmark/build/outputs/connected_android_test_additional_output/benchmark/connected/<device>/`

## Perfetto Trace Attribution

Open the `.perfetto-trace` files in [ui.perfetto.dev](https://ui.perfetto.dev) (or run `trace_processor_shell`) and inspect the tap-to-transition and first-scroll windows.

### 1. Frame Overruns & Missed Deadline Count (PerfettoSQL)

```sql
SELECT
  COUNT(*) AS total_frames,
  SUM(CASE WHEN (actual.dur - expected.dur) > 0 THEN 1 ELSE 0 END) AS missed_deadlines,
  ROUND(PERCENTILE(actual.dur / 1e6, 50), 2) AS frame_dur_p50_ms,
  ROUND(PERCENTILE(actual.dur / 1e6, 95), 2) AS frame_dur_p95_ms,
  ROUND(PERCENTILE(actual.dur / 1e6, 99), 2) AS frame_dur_p99_ms,
  ROUND(PERCENTILE((actual.dur - expected.dur) / 1e6, 50), 2) AS overrun_p50_ms,
  ROUND(PERCENTILE((actual.dur - expected.dur) / 1e6, 95), 2) AS overrun_p95_ms,
  ROUND(PERCENTILE((actual.dur - expected.dur) / 1e6, 99), 2) AS overrun_p99_ms
FROM actual_frame_timeline_slice actual
JOIN expected_frame_timeline_slice expected USING (display_frame_token)
JOIN process USING (upid)
WHERE process.name = 'dev.androidpods.app';
```

### 2. Four Attribution Buckets

Attribute every frame overrun (`frameOverrunMs > 0`) to one of these four buckets:

1. **Navigation animation**: `FloatingNavigationPill` `animateContentSize` / `AnimatedVisibility` (`expandHorizontally` / `shrinkHorizontally`), `AnimatedContent` crossfade, and `RenderThread` `DrawFrame` / shadow elevation layers.
2. **Composition**: `Compose:recompose`, `Compose:applyChanges`, and `AnimatedContent` screen recreation of `SettingsScreen` / `HomeScreen`.
3. **First Settings layout and draw**: `AndroidOwner:measureAndLayout`, `draw`, and `Record View#draw` for `SettingsScreenContent`'s eager `Column` cards and controls.
4. **Main-thread work**: ART JIT (`JIT compiling ...`, `VerifyClass`), `hasNotificationPermission`, `DataStore` reads, or binder IPC on the UI thread.

## Baseline Measurement Report Template

> **Sandbox status**: No Android device or emulator is attached in the sandbox environment. Populate the tables below from an on-device run before changing any production UI code.

### Run Metadata

- **Device class**: `[ ] Physical Pixel` / `[ ] Emulator (clearly labeled)`
- **Device model & build**: `<manufacturer> <model> (<device>), Android <release> (API <sdkInt>, <buildId>)`
- **Display refresh rate**: `<refreshRateHz> Hz`
- **Build type**: `benchmark` (`app/build.gradle.kts`)
- **CompilationMode**: `CompilationMode.Partial()`
- **Scroll gesture**: `x=50%, y=72% -> 25%, steps=24`

### FrameTimingMetric Results

| Scenario | Visit | `frameDurationCpuMs` p50 / p95 / p99 | `frameOverrunMs` p50 / p95 / p99 | Missed Deadlines | Primary Attribution Bucket |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Scenario A (`Home -> Settings -> Home -> Settings`) | First (fresh process) | _pending_ | _pending_ | _pending_ | _pending_ |
| Scenario A (`Home -> Settings -> Home -> Settings`) | Warmed (`WARM`) | _pending_ | _pending_ | _pending_ | _pending_ |
| Scenario B (Immediate Settings scroll, `0 ms`) | First (fresh process) | _pending_ | _pending_ | _pending_ | _pending_ |
| Scenario B (Immediate Settings scroll, `0 ms`) | Warmed (`WARM`) | _pending_ | _pending_ | _pending_ | _pending_ |
| Scenario C (Delayed Settings scroll, `2500 ms`) | First (fresh process) | _pending_ | _pending_ | _pending_ | _pending_ |
| Scenario C (Delayed Settings scroll, `2500 ms`) | Warmed (`WARM`) | _pending_ | _pending_ | _pending_ | _pending_ |
