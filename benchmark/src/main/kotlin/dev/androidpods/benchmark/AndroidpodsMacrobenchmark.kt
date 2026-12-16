// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.benchmark

import android.bluetooth.BluetoothManager
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import android.view.Display
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.FileInputStream
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Macrobenchmark and Perfetto profiling suite for Androidpods (`:app` `benchmark` build type).
 *
 * ## Running the Home/Settings profiling scenarios on-device
 * Prefer a physical Pixel device over an emulator, and clearly label emulator runs if no physical
 * device is attached. Keep device model, display refresh rate, `benchmark` build type,
 * [CompilationMode], and gesture parameters identical across Scenarios A, B, and C:
 *
 * ```bash
 * ./gradlew :benchmark:connectedBenchmarkAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.class=dev.androidpods.benchmark.AndroidpodsMacrobenchmark
 * ```
 *
 * Macrobenchmark automatically records a `.perfetto-trace` per iteration alongside
 * [FrameTimingMetric] (`frameDurationCpuMs`, `frameOverrunMs`, p50/p95/p99, missed deadlines) under
 * `benchmark/build/outputs/connected_android_test_additional_output/`.
 *
 * ## Metadata & Perfetto attribution
 * Each profiling test logs device metadata (manufacturer, model, Android release/build, display
 * refresh rate, `CompilationMode`, `benchmark` build type, and physical vs emulator classification)
 * under logcat tag `AndroidpodsBenchmark`. Inspect the captured Perfetto traces across the
 * tap-to-transition and scroll windows to attribute frame overruns to:
 * 1. Navigation pill animation (`FloatingNavigationPill` / `AnimatedContent`)
 * 2. Compose composition
 * 3. First Settings layout and draw (`RenderThread`)
 * 4. Main-thread work / ART JIT compilation
 */
@RunWith(AndroidJUnit4::class)
class AndroidpodsMacrobenchmark {
    @get:Rule val macrobenchmarkRule = MacrobenchmarkRule()
    @get:Rule val baselineProfileRule = BaselineProfileRule()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun coldStart() = macrobenchmarkRule.measureRepeated(
        packageName = PACKAGE_NAME,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        iterations = 10,
        startupMode = StartupMode.COLD,
        setupBlock = {
            grantRuntimePermissions()
            ensureCompanionAssociation()
            pressHome()
            killProcess()
        },
    ) {
        startActivityAndWait()
    }

    @Test
    fun topLevelNavigation() {
        warmUpNavigation()
        macrobenchmarkRule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(),
            iterations = 20,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                launchApp()
            },
        ) {
            navigateTopLevelDestinations()
        }
    }

    @Test
    fun navigationDoesNotGrowPssMoreThanTenPercent() {
        launchApp()
        repeat(MEMORY_WARM_UP_CYCLES) { navigateTopLevelDestinations() }
        val beforeMemory = settledMemorySnapshot()
        launchApp()
        repeat(MEMORY_MEASUREMENT_CYCLES) { navigateTopLevelDestinations() }
        val afterMemory = settledMemorySnapshot()
        Log.i(BENCHMARK_TAG, "navigationMemory before=$beforeMemory after=$afterMemory")

        assertTrue(
            "PSS grew: before=$beforeMemory after=$afterMemory",
            afterMemory.totalPssKb <= beforeMemory.totalPssKb * 1.10,
        )
    }

    @Test
    fun nonAncAirPods4FiftyHzMotionStreamStopsExplicitlyAndWithLifecycle() {
        launchApp()
        device.clickDestination("Controls")
        val isRequiredHardware = device.findObject(By.text("AirPods 4")) != null &&
            device.findObject(By.desc("Start Motion Stream"))?.isEnabled == true
        assumeTrue("Requires paired, active non-ANC AirPods 4 hardware", isRequiredHardware)

        repeat(5) { motionStreamCycle() }
        val beforePssKb = memorySnapshot().totalPssKb
        repeat(20) {
            device.clickDestination("Widgets")
            device.clickDestination("Controls")
            motionStreamCycle()
        }
        val afterPssKb = memorySnapshot().totalPssKb
        assertTrue(
            "PSS grew from ${beforePssKb}KB to ${afterPssKb}KB",
            afterPssKb <= beforePssKb * 1.10,
        )

        device.clickDestination("Start Motion Stream")
        device.pressHome()
        launchApp()
        device.clickDestination("Controls")
        assertTrue("Motion stream remained active after lifecycle stop", device.waitFor("Start Motion Stream") != null)
    }

    @Test
    fun generateBaselineProfile() = baselineProfileRule.collect(
        packageName = PACKAGE_NAME,
        includeInStartupProfile = true,
    ) {
        grantRuntimePermissions()
        ensureCompanionAssociation()
        pressHome()
        startActivityAndWait()
        navigateTopLevelDestinations()
        device.clickDestination("Controls")
    }

    /**
     * Scenario A (first visit): rapid `Home -> Settings -> Home -> Settings` via the floating
     * navigation pill without calling `waitForIdle()` between taps, starting from a freshly
     * launched process so first-entry composition, layout, draw, and uncompiled ART paths are
     * captured without cold-start splash frames in [FrameTimingMetric].
     */
    @Test
    fun rapidHomeSettingsSwitchFirstVisit() {
        logBenchmarkMetadata(scenario = "ScenarioA_RapidHomeSettingsSwitch", visitType = "first_visit")
        macrobenchmarkRule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = PROFILING_COMPILATION_MODE,
            iterations = FIRST_VISIT_ITERATIONS,
            startupMode = null,
            setupBlock = {
                prepareFreshProcessOnHome()
            },
        ) {
            rapidHomeSettingsSwitch()
        }
    }

    /**
     * Scenario A (warmed visits): rapid `Home -> Settings -> Home -> Settings` via the floating
     * navigation pill without calling `waitForIdle()` between taps after warmup iterations.
     */
    @Test
    fun rapidHomeSettingsSwitchWarmed() {
        logBenchmarkMetadata(scenario = "ScenarioA_RapidHomeSettingsSwitch", visitType = "warmed")
        warmUpHomeSettingsAndScroll()
        macrobenchmarkRule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = PROFILING_COMPILATION_MODE,
            iterations = WARMED_VISIT_ITERATIONS,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                launchApp()
                ensureOnHomeScreen()
            },
        ) {
            rapidHomeSettingsSwitch()
        }
    }

    /**
     * Scenario B (first visit): tap Settings and immediately perform the deterministic vertical
     * scroll gesture with zero delay and without calling `waitForIdle()`, starting from a freshly
     * launched process.
     */
    @Test
    fun immediateSettingsScrollFirstVisit() {
        logBenchmarkMetadata(scenario = "ScenarioB_ImmediateSettingsScroll", visitType = "first_visit")
        macrobenchmarkRule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = PROFILING_COMPILATION_MODE,
            iterations = FIRST_VISIT_ITERATIONS,
            startupMode = null,
            setupBlock = {
                prepareFreshProcessOnHome()
            },
        ) {
            tapSettingsAndScrollImmediately()
        }
    }

    /**
     * Scenario B (warmed visits): tap Settings and immediately perform the deterministic vertical
     * scroll gesture with zero delay and without calling `waitForIdle()` after warmup iterations.
     */
    @Test
    fun immediateSettingsScrollWarmed() {
        logBenchmarkMetadata(scenario = "ScenarioB_ImmediateSettingsScroll", visitType = "warmed")
        warmUpHomeSettingsAndScroll()
        macrobenchmarkRule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = PROFILING_COMPILATION_MODE,
            iterations = WARMED_VISIT_ITERATIONS,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                launchApp()
                ensureOnHomeScreen()
            },
        ) {
            tapSettingsAndScrollImmediately()
        }
    }

    /**
     * Scenario C (first visit control): open Settings from a freshly launched process, wait
     * [SETTINGS_SETTLE_DELAY_MS] (2500 ms) for entry animations to settle, and then execute the
     * identical deterministic vertical scroll gesture used in Scenario B.
     */
    @Test
    fun delayedSettingsScrollFirstVisit() {
        logBenchmarkMetadata(scenario = "ScenarioC_DelayedSettingsScroll", visitType = "first_visit")
        macrobenchmarkRule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = PROFILING_COMPILATION_MODE,
            iterations = FIRST_VISIT_ITERATIONS,
            startupMode = null,
            setupBlock = {
                prepareFreshProcessOnHome()
                openSettingsAndWaitToSettle()
            },
        ) {
            traceSection("ScenarioC:DelayedScroll") {
                device.scrollSettingsVertically()
            }
            device.waitForIdle()
        }
    }

    /**
     * Scenario C (warmed visits control): open Settings after warmup iterations, wait
     * [SETTINGS_SETTLE_DELAY_MS] (2500 ms) for entry animations to settle, and then execute the
     * identical deterministic vertical scroll gesture used in Scenario B.
     */
    @Test
    fun delayedSettingsScrollWarmed() {
        logBenchmarkMetadata(scenario = "ScenarioC_DelayedSettingsScroll", visitType = "warmed")
        warmUpHomeSettingsAndScroll()
        macrobenchmarkRule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = PROFILING_COMPILATION_MODE,
            iterations = WARMED_VISIT_ITERATIONS,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                launchApp()
                ensureOnHomeScreen()
                openSettingsAndWaitToSettle()
            },
        ) {
            traceSection("ScenarioC:DelayedScroll") {
                device.scrollSettingsVertically()
            }
            device.waitForIdle()
        }
    }

    private fun warmUpNavigation() = repeat(5) {
        launchApp()
        navigateTopLevelDestinations()
    }

    private fun warmUpHomeSettingsAndScroll() {
        launchApp()
        repeat(PROFILING_WARM_UP_CYCLES) {
            ensureOnHomeScreen()
            device.tapDestinationImmediately("Settings")
            requireNotNull(device.waitForAppObject(By.text(SETTINGS_SCREEN_TEXT))) {
                "Settings did not appear during warmup"
            }
            device.scrollSettingsVertically()
            device.waitForIdle()
            ensureOnHomeScreen()
        }
    }

    private fun MacrobenchmarkScope.prepareFreshProcessOnHome() {
        pressHome()
        killProcess()
        dropShaderCache()
        launchApp()
    }

    private fun ensureOnHomeScreen() {
        if (device.findObject(By.text(HOME_SCREEN_TEXT).pkg(PACKAGE_NAME)) == null) {
            device.clickDestination("Home")
            requireNotNull(device.waitForAppObject(By.text(HOME_SCREEN_TEXT))) {
                "Home did not appear during setup reset"
            }
            device.wait(Until.gone(By.text(SETTINGS_SCREEN_TEXT).pkg(PACKAGE_NAME)), UI_TIMEOUT_MS)
        }
    }

    private fun rapidHomeSettingsSwitch() {
        traceSection("ScenarioA:RapidHomeSettingsSwitch") {
            device.tapDestinationImmediately("Home")
            device.tapDestinationImmediately("Settings")
            device.tapDestinationImmediately("Home")
            device.tapDestinationImmediately("Settings")
        }
        // Wait only after the final tap so the trailing transition window is captured in full.
        requireNotNull(device.waitForAppObject(By.text(SETTINGS_SCREEN_TEXT))) {
            "Settings did not appear after rapid Home/Settings switch"
        }
        device.waitForIdle()
    }

    private fun tapSettingsAndScrollImmediately() {
        traceSection("ScenarioB:TapSettingsAndImmediateScroll") {
            device.tapDestinationImmediately("Settings")
            device.scrollSettingsVertically()
        }
        device.waitForIdle()
    }

    private fun openSettingsAndWaitToSettle() {
        device.tapDestinationImmediately("Settings")
        requireNotNull(device.waitForAppObject(By.text(SETTINGS_SCREEN_TEXT))) {
            "Settings did not appear before settle wait"
        }
        SystemClock.sleep(SETTINGS_SETTLE_DELAY_MS)
    }

    private fun navigateTopLevelDestinations() {
        device.navigateTo("Controls", CONTROLS_SCREEN_TEXT, HOME_SCREEN_TEXT)
        device.navigateTo("Widgets", WIDGETS_SCREEN_TEXT, CONTROLS_SCREEN_TEXT)
        device.navigateTo("Settings", SETTINGS_SCREEN_TEXT, WIDGETS_SCREEN_TEXT)
        device.navigateTo("Home", HOME_SCREEN_TEXT, SETTINGS_SCREEN_TEXT)
    }

    private fun motionStreamCycle() {
        device.clickDestination("Start Motion Stream")
        assertTrue("Motion stream did not start", device.waitFor("Stop Motion Stream") != null)
        device.clickDestination("Stop Motion Stream")
        assertTrue("Motion stream did not stop", device.waitFor("Start Motion Stream") != null)
    }

    private fun launchApp() {
        grantRuntimePermissions()
        ensureCompanionAssociation()
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(PACKAGE_NAME, "$PACKAGE_NAME.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        InstrumentationRegistry.getInstrumentation().context.startActivity(intent)
        requireNotNull(device.waitFor("Home")) { "Androidpods did not launch" }
    }

    private fun ensureCompanionAssociation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val benchmarkPackage = instrumentation.context.packageName
        instrumentation.uiAutomation.grantRuntimePermission(
            benchmarkPackage,
            "android.permission.BLUETOOTH_CONNECT",
        )
        val airPodsAddress = instrumentation.context
            .getSystemService(BluetoothManager::class.java)
            .adapter
            .bondedDevices
            .singleOrNull { it.name?.contains("AirPods", ignoreCase = true) == true }
            ?.address
            ?: return
        require(MAC_ADDRESS.matches(airPodsAddress)) { "Invalid paired-device address" }
        val packageMarker = "mPackageName='$PACKAGE_NAME'"
        val existingAssociations = instrumentation.uiAutomation
            .executeShellCommand("cmd companiondevice list 0")
            .readText()
        if (packageMarker in existingAssociations) return

        instrumentation.uiAutomation
            .executeShellCommand("cmd companiondevice associate 0 $PACKAGE_NAME $airPodsAddress")
            .readText()
        val updatedAssociations = instrumentation.uiAutomation
            .executeShellCommand("cmd companiondevice list 0")
            .readText()
        require(packageMarker in updatedAssociations) { "Could not associate paired AirPods" }
    }

    private fun grantRuntimePermissions() {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        listOf(
            "android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.POST_NOTIFICATIONS",
        ).forEach { permission ->
            uiAutomation.grantRuntimePermission(PACKAGE_NAME, permission)
        }
    }

    private fun UiDevice.clickDestination(description: String) {
        repeat(2) {
            val destination = requireNotNull(waitFor(description)) {
                "Missing navigation target: $description"
            }
            try {
                destination.click()
                waitForIdle()
                return
            } catch (_: StaleObjectException) {
                // A connection pop-up can replace the activity window between lookup and click.
            }
        }
        error("Navigation target stayed stale: $description")
    }

    /**
     * Non-blocking variant of [clickDestination] that dispatches the tap without calling
     * [UiDevice.waitForIdle], preserving rapid retargeting and immediate-scroll overlap.
     */
    private fun UiDevice.tapDestinationImmediately(description: String) {
        repeat(2) {
            val destination = requireNotNull(waitFor(description)) {
                "Missing navigation target: $description"
            }
            try {
                destination.click()
                return
            } catch (_: StaleObjectException) {
                // A connection pop-up or pill resize can invalidate the node between lookup and click.
            }
        }
        error("Navigation target stayed stale: $description")
    }

    /**
     * Deterministic vertical scroll gesture shared by Scenarios B and C so start coordinates,
     * end coordinates, and swipe speed remain identical across immediate and delayed runs.
     */
    private fun UiDevice.scrollSettingsVertically() {
        val x = displayWidth / 2
        val startY = (displayHeight * SETTINGS_SCROLL_START_Y_FRACTION).toInt()
        val endY = (displayHeight * SETTINGS_SCROLL_END_Y_FRACTION).toInt()
        swipe(x, startY, x, endY, SETTINGS_SCROLL_SWIPE_STEPS)
    }

    private fun logBenchmarkMetadata(scenario: String, visitType: String) {
        val context = InstrumentationRegistry.getInstrumentation().context
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val refreshRateHz = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: -1f
        val isEmulator = isRunningOnEmulator()
        val hardwareClass = when {
            isEmulator -> "emulator"
            Build.MANUFACTURER.equals("Google", ignoreCase = true) &&
                Build.MODEL.contains("Pixel", ignoreCase = true) -> "physical_pixel"
            else -> "physical_other"
        }
        Log.i(
            BENCHMARK_TAG,
            "metadata scenario=$scenario visitType=$visitType " +
                "manufacturer=${Build.MANUFACTURER} model=${Build.MODEL} device=${Build.DEVICE} " +
                "android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT} build=${Build.DISPLAY} " +
                "refreshRateHz=${"%.2f".format(refreshRateHz)} " +
                "compilationMode=$PROFILING_COMPILATION_MODE buildType=benchmark " +
                "hardwareClass=$hardwareClass " +
                "scrollStartYFraction=$SETTINGS_SCROLL_START_Y_FRACTION " +
                "scrollEndYFraction=$SETTINGS_SCROLL_END_Y_FRACTION " +
                "scrollSwipeSteps=$SETTINGS_SCROLL_SWIPE_STEPS",
        )
    }

    private fun isRunningOnEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val product = Build.PRODUCT.lowercase()
        return fingerprint.startsWith("generic") ||
            fingerprint.contains("emulator") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            hardware.contains("goldfish") ||
            hardware.contains("ranchu") ||
            product.contains("sdk_gphone") ||
            product.contains("emulator")
    }

    private inline fun <T> traceSection(label: String, block: () -> T): T {
        Trace.beginSection(label)
        return try {
            block()
        } finally {
            Trace.endSection()
        }
    }

    private fun UiDevice.navigateTo(
        description: String,
        expectedScreenText: String,
        previousScreenText: String,
    ) {
        clickDestination(description)
        requireNotNull(waitForAppObject(By.text(expectedScreenText))) {
            "Destination did not appear: $description"
        }
        require(wait(Until.gone(By.text(previousScreenText).pkg(PACKAGE_NAME)), UI_TIMEOUT_MS)) {
            "Previous destination did not finish exiting: $description"
        }
    }

    private fun UiDevice.waitFor(description: String): UiObject2? =
        waitForAppObject(By.desc(description))

    private fun UiDevice.waitForAppObject(selector: BySelector): UiObject2? {
        val appSelector = selector.pkg(PACKAGE_NAME)
        var target = wait(Until.findObject(appSelector), UI_TIMEOUT_MS)
        if (target == null && findObject(By.desc(POPUP_CLOSE_DESCRIPTION).pkg(PACKAGE_NAME)) != null) {
            pressBack()
            target = wait(Until.findObject(appSelector), UI_TIMEOUT_MS)
        }
        return target
    }

    private fun memorySnapshot(): MemorySnapshot {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("dumpsys meminfo $PACKAGE_NAME")
        val output = descriptor.readText()
        return MemorySnapshot(
            totalPssKb = output.memoryValue(TOTAL_PSS, "TOTAL PSS"),
            javaHeapKb = output.memoryValue(JAVA_HEAP, "Java Heap"),
            nativeHeapKb = output.memoryValue(NATIVE_HEAP, "Native Heap"),
            codeKb = output.memoryValue(CODE, "Code"),
            graphicsKb = output.memoryValue(GRAPHICS, "Graphics"),
            privateOtherKb = output.memoryValue(PRIVATE_OTHER, "Private Other"),
            systemKb = output.memoryValue(SYSTEM, "System"),
        )
    }

    private fun settledMemorySnapshot(): MemorySnapshot {
        device.pressHome()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("am send-trim-memory $PACKAGE_NAME COMPLETE")
            .readText()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("cmd activity compact full $PACKAGE_NAME")
            .readText()
        SystemClock.sleep(MEMORY_SETTLE_MS)
        return memorySnapshot()
    }

    private fun String.memoryValue(pattern: Regex, label: String): Long =
        requireNotNull(pattern.find(this)?.groupValues?.get(1)?.toLong()) {
            "$label missing from dumpsys meminfo"
        }

    private fun ParcelFileDescriptor.readText(): String =
        FileInputStream(fileDescriptor).bufferedReader().use { it.readText() }

    private companion object {
        const val PACKAGE_NAME = "dev.androidpods.app"
        const val BENCHMARK_TAG = "AndroidpodsBenchmark"
        const val UI_TIMEOUT_MS = 5_000L
        const val MEMORY_WARM_UP_CYCLES = 20
        const val MEMORY_MEASUREMENT_CYCLES = 20
        const val MEMORY_SETTLE_MS = 1_000L
        const val PROFILING_WARM_UP_CYCLES = 5
        const val FIRST_VISIT_ITERATIONS = 5
        const val WARMED_VISIT_ITERATIONS = 10
        const val SETTINGS_SETTLE_DELAY_MS = 2_500L
        const val SETTINGS_SCROLL_START_Y_FRACTION = 0.72f
        const val SETTINGS_SCROLL_END_Y_FRACTION = 0.25f
        const val SETTINGS_SCROLL_SWIPE_STEPS = 24
        val PROFILING_COMPILATION_MODE = CompilationMode.Partial()
        const val HOME_SCREEN_TEXT = "Androidpods"
        const val CONTROLS_SCREEN_TEXT = "Custom Gestures & Audio Tuning"
        const val WIDGETS_SCREEN_TEXT = "Home Screen Battery Glance"
        const val SETTINGS_SCREEN_TEXT = "Preferences & Diagnostics"
        const val POPUP_CLOSE_DESCRIPTION = "Close Pop-up"
        val MAC_ADDRESS = Regex("(?:[0-9A-F]{2}:){5}[0-9A-F]{2}", RegexOption.IGNORE_CASE)
        val TOTAL_PSS = Regex("TOTAL PSS:\\s+(\\d+)")
        val JAVA_HEAP = Regex("(?m)^\\s*Java Heap:\\s+(\\d+)")
        val NATIVE_HEAP = Regex("(?m)^\\s*Native Heap:\\s+(\\d+)")
        val CODE = Regex("(?m)^\\s*Code:\\s+(\\d+)")
        val GRAPHICS = Regex("(?m)^\\s*Graphics:\\s+(\\d+)")
        val PRIVATE_OTHER = Regex("(?m)^\\s*Private Other:\\s+(\\d+)")
        val SYSTEM = Regex("(?m)^\\s*System:\\s+(\\d+)")
    }
}

private data class MemorySnapshot(
    val totalPssKb: Long,
    val javaHeapKb: Long,
    val nativeHeapKb: Long,
    val codeKb: Long,
    val graphicsKb: Long,
    val privateOtherKb: Long,
    val systemKb: Long,
)
