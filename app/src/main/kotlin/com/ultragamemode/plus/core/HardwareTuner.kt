/*
 * Ultra Game Mode+ Ultimate — Runtime-Only Root Hardware Controller
 * Author: Rakibul Islam Rifat / Black Rose
 */
package com.ultragamemode.plus.core

import android.content.Context
import androidx.compose.runtime.Immutable
import com.topjohnwu.superuser.Shell
import com.ultragamemode.plus.R
import com.ultragamemode.plus.security.IntegrityGuard
import com.ultragamemode.plus.security.StrVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class CpuClusterInfo(
    val policyName: String,
    val label: String,
    val relatedCpus: String,
    val infoMinKhz: Int,
    val infoMaxKhz: Int,
    val curMinKhz: Int,
    val curMaxKhz: Int,
    val curFreqKhz: Int,
    val governor: String,
    val availFreqsKhz: List<Int>,
    val availGovernors: List<String>
) {
    val curMhz: Int get() = curFreqKhz / 1000
    val minMhz: Int get() = curMinKhz / 1000
    val maxMhz: Int get() = curMaxKhz / 1000
    val hwMinMhz: Int get() = infoMinKhz / 1000
    val hwMaxMhz: Int get() = infoMaxKhz / 1000
}

@Immutable
data class GpuInfo(
    val available: Boolean = false,
    val vendor: String = "Adreno",
    val devfreqPath: String = "",
    val curMhz: Int = 0,
    val minMhz: Int = 0,
    val maxMhz: Int = 0,
    val hwMinMhz: Int = 0,
    val hwMaxMhz: Int = 0,
    val loadPct: Int = 0,
    val governor: String = "msm-adreno-tz",
    val availFreqsMhz: List<Int> = emptyList(),
    val availGovernors: List<String> = emptyList(),
    val forceOn: Boolean = false
)

@Immutable
data class DisplayModeOption(
    val hz: Int,
    val sfModeId: Int,
    val width: Int,
    val height: Int
)

@Immutable
data class LiveHardwareState(
    val initialized: Boolean = false,
    val hasRoot: Boolean = false,
    val clusters: List<CpuClusterInfo> = emptyList(),
    val coreOnline: List<Boolean> = List(8) { true },
    val gpu: GpuInfo = GpuInfo(),
    val ramUsedGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val cpuTempC: Float = 0f,
    val gpuTempC: Float = 0f,
    val activeDisplayHz: Int = 60,
    val supportedDisplayModes: List<DisplayModeOption> = emptyList(),
    val currentFps: Int = 0
)

@Immutable
data class ManualClusterTarget(
    val policyName: String,
    val minKhz: Int,
    val maxKhz: Int,
    val governor: String
)

@Immutable
data class ManualTuningSpec(
    val clusters: List<ManualClusterTarget> = emptyList(),
    val gpuMinMhz: Int = 0,
    val gpuMaxMhz: Int = 0,
    val gpuForceOn: Boolean = false,
    val thermalBypass: Boolean = false,
    val thermalCutoffC: Int = 90,
    val cpusetPreset: String = "stock"
)

@Immutable
data class FpsSessionRecord(
    val id: Long,
    val startedAt: Long,
    val durationSec: Int,
    val avgFps: Float,
    val low1PctFps: Float,
    val minFps: Int,
    val maxFps: Int,
    val peakCpuC: Float,
    val peakBattC: Float,
    val sampleCount: Int
)

/**
 * Runtime-only Root Hardware Controller (v10.0 Ultimate).
 *
 * Implements FT CPU MAX manual CPU/GPU/Core/CPUSET/Thermal Limit + Real-Temp Cutoff,
 * Original CPU/GPU Backup & Restore, RAM/DDR/UFS/VM Acceleration, SurfaceFlinger Display Hz Unlock,
 * Vivo Touch Boost, and One-Tap Full Stock Restore.
 *
 * Temporary-Root Safety Guarantee:
 *  - ZERO modifications to /system, /vendor, /boot, /dtbo, or persistent Magisk modules.
 *  - All writes are volatile sysfs/proc/settings/runtime-props that revert cleanly on restore or reboot.
 */
object HardwareTuner {

    private const val PREF_BACKUP = "ugm_hw_original_backup"
    private const val PREF_RAM_ORIG = "ugm_ram_ufs_originals"
    private const val PREF_FPS_SESSIONS = "ugm_fps_sessions"
    private const val MANUAL_STATE_ENV = "/data/local/tmp/ugm_manual_active.env"

    private val ioMutex = Mutex()

    private val _hwState = MutableStateFlow(LiveHardwareState())
    val hwState: StateFlow<LiveHardwareState> = _hwState.asStateFlow()

    private val _manualActive = MutableStateFlow(false)
    val manualActive: StateFlow<Boolean> = _manualActive.asStateFlow()

    private val _thermalBypassActive = MutableStateFlow(false)
    val thermalBypassActive: StateFlow<Boolean> = _thermalBypassActive.asStateFlow()

    private val _thermalCutoffTripped = MutableStateFlow(false)
    val thermalCutoffTripped: StateFlow<Boolean> = _thermalCutoffTripped.asStateFlow()

    private val _activeManualSpec = MutableStateFlow<ManualTuningSpec?>(null)
    val activeManualSpec: StateFlow<ManualTuningSpec?> = _activeManualSpec.asStateFlow()

    private val _activeRamProfile = MutableStateFlow("stock")
    val activeRamProfile: StateFlow<String> = _activeRamProfile.asStateFlow()

    private val _activeDisplayHzLock = MutableStateFlow(0) // 0 = Auto
    val activeDisplayHzLock: StateFlow<Int> = _activeDisplayHzLock.asStateFlow()

    private val _activeTouchTier = MutableStateFlow("stock")
    val activeTouchTier: StateFlow<String> = _activeTouchTier.asStateFlow()

    private val _saturation = MutableStateFlow(1.0f)
    val saturation: StateFlow<Float> = _saturation.asStateFlow()

    private val _fpsSessions = MutableStateFlow<List<FpsSessionRecord>>(emptyList())
    val fpsSessions: StateFlow<List<FpsSessionRecord>> = _fpsSessions.asStateFlow()

    // Genuine thermal services ONLY (NEVER stop Vivo vdtf / vivoperfservice / vivosymphony / perfservice — causes OriginOS 7 call & UI freezes!)
    private const val THERMAL_SVC_LIST =
        "thermal-engine vendor.thermal-engine thermal-engine-v2 vendor.thermal-engine-v2 " +
            "vendor.thermal-hal vendor.thermal-hal-2-0 vendor.qti-thermal qti_thermal " +
            "thermal_manager thermal thermald mi_thermald thermalloadalgod thermal_core mtk_thermal poweropt-service"

    private const val VIVO_PERF_KEEPALIVE_SVCS =
        "vdtf vivo-vdtf-service vendor.vivoperfservice vivo-vperf-hal-1-0 vendor.vivosymphonyservice vendor.perfservice"

    /**
     * Full hardware scan: CPU clusters, cores, GPU KGSL, RAM, real CPU/GPU temps, SurfaceFlinger display modes.
     */
    suspend fun scanHardware(includeDisplayModes: Boolean = true): LiveHardwareState = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (IntegrityGuard.isTampered(null)) {
                val blocked = _hwState.value.copy(initialized = true, hasRoot = false)
                _hwState.value = blocked
                return@withLock blocked
            }
            val shell = runCatching { Shell.getShell() }.getOrNull()
            if (shell == null || !shell.isRoot) {
                val empty = _hwState.value.copy(initialized = true, hasRoot = false)
                _hwState.value = empty
                return@withLock empty
            }
            val cpuBase = StrVault.s(StrVault.SYS_CPUFREQ)
            val kgsl = StrVault.s(StrVault.SYS_KGSL)
            val thermalDir = StrVault.s(StrVault.SYS_THERMAL)
            val vtsKey = StrVault.s(StrVault.SET_VTS_PARA)

            val script = buildString {
                appendLine("""
                    for p in $cpuBase/policy*; do
                      [ -d "${'$'}p" ] || continue
                      pn="${'$'}{p##*/}"
                      rel=${'$'}(cat "${'$'}p/related_cpus" 2>/dev/null | tr '\n' ' ')
                      imin=${'$'}(cat "${'$'}p/cpuinfo_min_freq" 2>/dev/null)
                      imax=${'$'}(cat "${'$'}p/cpuinfo_max_freq" 2>/dev/null)
                      smin=${'$'}(cat "${'$'}p/scaling_min_freq" 2>/dev/null)
                      smax=${'$'}(cat "${'$'}p/scaling_max_freq" 2>/dev/null)
                      scur=${'$'}(cat "${'$'}p/scaling_cur_freq" 2>/dev/null)
                      sgov=${'$'}(cat "${'$'}p/scaling_governor" 2>/dev/null)
                      af=${'$'}(cat "${'$'}p/scaling_available_frequencies" 2>/dev/null | tr '\n' ' ')
                      ag=${'$'}(cat "${'$'}p/scaling_available_governors" 2>/dev/null | tr '\n' ' ')
                      echo "POL|${'$'}pn|${'$'}rel|${'$'}imin|${'$'}imax|${'$'}smin|${'$'}smax|${'$'}scur|${'$'}sgov|${'$'}af|${'$'}ag"
                    done
                    CORES=""
                    for i in 0 1 2 3 4 5 6 7; do
                      if [ -f "/sys/devices/system/cpu/cpu${'$'}i/online" ]; then
                        v=${'$'}(cat "/sys/devices/system/cpu/cpu${'$'}i/online" 2>/dev/null)
                        CORES="${'$'}CORES ${'$'}{v:-1}"
                      else
                        CORES="${'$'}CORES 1"
                      fi
                    done
                    echo "CORES|${'$'}CORES"
                    if [ -d $kgsl ]; then
                      gcur=${'$'}(cat $kgsl/gpuclk 2>/dev/null)
                      gmin=${'$'}(cat $kgsl/devfreq/min_freq 2>/dev/null)
                      gmax=${'$'}(cat $kgsl/devfreq/max_freq 2>/dev/null)
                      gload=${'$'}(cat $kgsl/gpu_busy_percentage 2>/dev/null | tr -dc '0-9')
                      ggov=${'$'}(cat $kgsl/devfreq/governor 2>/dev/null)
                      gaf=${'$'}(cat $kgsl/gpu_available_frequencies 2>/dev/null | tr '\n' ' ')
                      gag=${'$'}(cat $kgsl/devfreq/available_governors 2>/dev/null | tr '\n' ' ')
                      gfon=${'$'}(cat $kgsl/force_clk_on 2>/dev/null)
                      echo "GPU|Adreno|$kgsl/devfreq|${'$'}gcur|${'$'}gmin|${'$'}gmax|${'$'}gload|${'$'}ggov|${'$'}gaf|${'$'}gag|${'$'}gfon"
                    else
                      MDEV=""
                      for md in /sys/class/devfreq/*mali* /sys/class/devfreq/*gpu* /sys/class/devfreq/*gpufreq*; do
                        case "${'$'}{md##*/}" in *gpubw*) continue ;; esac
                        if [ -d "${'$'}md" ] && [ -f "${'$'}md/available_frequencies" ]; then MDEV="${'$'}md"; break; fi
                      done
                      if [ -n "${'$'}MDEV" ]; then
                        gcur=${'$'}(cat "${'$'}MDEV/cur_freq" 2>/dev/null)
                        gmin=${'$'}(cat "${'$'}MDEV/min_freq" 2>/dev/null)
                        gmax=${'$'}(cat "${'$'}MDEV/max_freq" 2>/dev/null)
                        gload=${'$'}(cat /sys/module/ged/parameters/gpu_loading 2>/dev/null | tr -dc '0-9')
                        ggov=${'$'}(cat "${'$'}MDEV/governor" 2>/dev/null)
                        gaf=${'$'}(cat "${'$'}MDEV/available_frequencies" 2>/dev/null | tr '\n' ' ')
                        gag=${'$'}(cat "${'$'}MDEV/available_governors" 2>/dev/null | tr '\n' ' ')
                        gfon=${'$'}(cat /sys/module/ged/parameters/gpu_boost_enable 2>/dev/null)
                        echo "GPU|MediaTek|${'$'}MDEV|${'$'}gcur|${'$'}gmin|${'$'}gmax|${'$'}{gload:-0}|${'$'}{ggov:-simple_ondemand}|${'$'}gaf|${'$'}gag|${'$'}{gfon:-0}"
                      elif [ -f /sys/kernel/ged/hal/current_freqency ]; then
                        gcur=${'$'}(awk '{print ${'$'}1}' /sys/kernel/ged/hal/current_freqency 2>/dev/null)
                        gload=${'$'}(cat /sys/module/ged/parameters/gpu_loading 2>/dev/null | tr -dc '0-9')
                        echo "GPU|MediaTek||${'$'}{gcur:-0}|0|0|${'$'}{gload:-0}|ged|||0"
                      fi
                    fi
                    MT=${'$'}(awk '/MemTotal:/{print ${'$'}2}' /proc/meminfo 2>/dev/null)
                    MA=${'$'}(awk '/MemAvailable:/{print ${'$'}2}' /proc/meminfo 2>/dev/null)
                    echo "RAM|${'$'}MT|${'$'}MA"
                    CT=0; GT=0
                    for tz in $thermalDir/thermal_zone*; do
                      [ -r "${'$'}tz/type" ] || continue
                      tp=${'$'}(cat "${'$'}tz/type" 2>/dev/null | tr 'A-Z' 'a-z')
                      case "${'$'}tp" in
                        *socd*|*step*|*usr*|*ntc*|*vts*|*skin*|*shell*|*board*|*xo*|*quiet*|*batt*|*chg*|*pmic*|*usb*|*modem*) continue ;;
                      esac
                      tv=${'$'}(cat "${'$'}tz/temp" 2>/dev/null)
                      case "${'$'}tv" in ''|*[!0-9-]*) continue ;; -*) continue ;; esac
                      [ "${'$'}tv" -gt 1000 ] && tc=${'$'}((tv / 100)) || tc=${'$'}((tv * 10))
                      [ "${'$'}tc" -lt 150 ] || [ "${'$'}tc" -gt 1250 ] && continue
                      case "${'$'}tp" in
                        *tsens_tz_sensor*|*cpu-*|*cpuss*|*mtktscpu*|*cpu*|*tsens*) [ "${'$'}tc" -gt "${'$'}CT" ] && CT="${'$'}tc" ;;
                        *gpuss*|*gpu*) [ "${'$'}tc" -gt "${'$'}GT" ] && GT="${'$'}tc" ;;
                      esac
                    done
                    echo "TEMPS|${'$'}CT|${'$'}GT"
                    VTS=${'$'}(settings get system $vtsKey 2>/dev/null)
                    echo "TOUCH|${'$'}VTS"
                """.trimIndent())
                if (includeDisplayModes || _hwState.value.supportedDisplayModes.isEmpty()) {
                    appendLine("""
                        dumpsys SurfaceFlinger 2>/dev/null | grep -E 'activeMode|vsyncRate=|peakRefreshRate=' | head -n 64 | while IFS= read -r l; do
                          echo "SF|${'$'}l"
                        done
                    """.trimIndent())
                }
            }

            val res = Shell.cmd(script).exec()
            val clusters = mutableListOf<CpuClusterInfo>()
            var coreOnline = List(8) { true }
            var gpuInfo = _hwState.value.gpu
            var ramUsedGb = _hwState.value.ramUsedGb
            var ramTotalGb = _hwState.value.ramTotalGb
            var cpuTempC = _hwState.value.cpuTempC
            var gpuTempC = _hwState.value.gpuTempC
            var activeHz = _hwState.value.activeDisplayHz
            val sfModes = mutableListOf<DisplayModeOption>()
            var nativeW = 0
            var nativeH = 0

            for (line in res.out) {
                when {
                    line.startsWith("POL|") -> {
                        val p = line.split("|")
                        if (p.size >= 11) {
                            val name = p[1].trim()
                            val rel = p[2].trim()
                            val imin = p[3].trim().toIntOrNull() ?: 300000
                            val imax = p[4].trim().toIntOrNull() ?: 2000000
                            val smin = p[5].trim().toIntOrNull() ?: imin
                            val smax = p[6].trim().toIntOrNull() ?: imax
                            val scur = p[7].trim().toIntOrNull() ?: smin
                            val sgov = p[8].trim().ifEmpty { "walt" }
                            val af = p[9].trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.distinct().sorted()
                            val availFreqs = if (af.isEmpty()) listOf(imin, imax).distinct().sorted() else {
                                (af + imin + imax).distinct().sorted()
                            }
                            val ag = p[10].trim().split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
                            clusters += CpuClusterInfo(
                                policyName = name,
                                label = inferClusterLabel(name, rel, imax),
                                relatedCpus = rel,
                                infoMinKhz = imin,
                                infoMaxKhz = imax,
                                curMinKhz = smin,
                                curMaxKhz = smax,
                                curFreqKhz = scur,
                                governor = sgov,
                                availFreqsKhz = availFreqs,
                                availGovernors = ag.ifEmpty { listOf("walt", "schedutil", "performance") }
                            )
                        }
                    }
                    line.startsWith("CORES|") -> {
                        val vals = line.removePrefix("CORES|").trim().split(Regex("\\s+"))
                        if (vals.isNotEmpty()) {
                            coreOnline = vals.map { it != "0" }
                        }
                    }
                    line.startsWith("GPU|") -> {
                        val p = line.split("|")
                        if (p.size >= 11) {
                            val vendor = p[1].trim()
                            val dfPath = p[2].trim()
                            fun toMhz(raw: Long): Int = when {
                                raw >= 10_000_000L -> (raw / 1_000_000L).toInt()
                                raw >= 10_000L -> (raw / 1_000L).toInt()
                                else -> raw.toInt()
                            }
                            val curRaw = p[3].trim().toLongOrNull() ?: 0L
                            val minRaw = p[4].trim().toLongOrNull() ?: 0L
                            val maxRaw = p[5].trim().toLongOrNull() ?: 0L
                            val load = p[6].trim().toIntOrNull() ?: 0
                            val defGov = if (vendor == "Adreno") "msm-adreno-tz" else "simple_ondemand"
                            val gov = p[7].trim().ifEmpty { defGov }
                            val availMhz = p[8].trim().split(Regex("\\s+"))
                                .mapNotNull { it.toLongOrNull() }
                                .map { toMhz(it) }
                                .filter { it > 0 }
                                .distinct()
                                .sorted()
                            val availGovs = p[9].trim().split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
                            val fon = p[10].trim() == "1"
                            val curM = toMhz(curRaw)
                            gpuInfo = GpuInfo(
                                available = availMhz.isNotEmpty() || curM > 0,
                                vendor = vendor,
                                devfreqPath = dfPath,
                                curMhz = curM,
                                minMhz = toMhz(minRaw),
                                maxMhz = toMhz(maxRaw),
                                hwMinMhz = availMhz.firstOrNull() ?: (if (curM > 0) curM else 231),
                                hwMaxMhz = availMhz.lastOrNull() ?: (if (curM > 0) curM else 903),
                                loadPct = load,
                                governor = gov,
                                availFreqsMhz = availMhz,
                                availGovernors = availGovs.ifEmpty { listOf(defGov) },
                                forceOn = fon
                            )
                        }
                    }
                    line.startsWith("RAM|") -> {
                        val p = line.split("|")
                        val totalKb = p.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
                        val availKb = p.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L
                        if (totalKb > 0L) {
                            ramTotalGb = totalKb / (1024f * 1024f)
                            ramUsedGb = ((totalKb - availKb).coerceAtLeast(0L)) / (1024f * 1024f)
                        }
                    }
                    line.startsWith("TEMPS|") -> {
                        val p = line.split("|")
                        val ct10 = p.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
                        val gt10 = p.getOrNull(2)?.trim()?.toIntOrNull() ?: 0
                        if (ct10 > 0) cpuTempC = ct10 / 10f
                        if (gt10 > 0) gpuTempC = gt10 / 10f
                    }
                    line.startsWith("TOUCH|") -> {
                        val vts = line.removePrefix("TOUCH|").trim()
                        _activeTouchTier.value = when (vts) {
                            "1,7,7,7" -> "ultra"
                            "1,5,5,5" -> "esports"
                            else -> "stock"
                        }
                    }
                    line.startsWith("SF|") -> {
                        val s = line.removePrefix("SF|")
                        val resMatch = Regex("""(?:resolution=|width=)(\d+)(?:x|,\s*height=)(\d+)""").find(s)
                        val hzMatch = Regex("""(?:vsyncRate|peakRefreshRate|fps)=([\d.]+)""").find(s)
                        val idMatch = Regex("""\bid=(\d+)\b""").find(s)
                        val w = resMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        val h = resMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
                        val hz = hzMatch?.groupValues?.get(1)?.toFloatOrNull()?.let { Math.round(it) } ?: 0
                        if (s.contains("activeMode")) {
                            if (hz > 0) activeHz = hz
                            if (w > 0 && h > 0) {
                                nativeW = w; nativeH = h
                            }
                        }
                        if (idMatch != null && hz > 0 && w > 0 && h > 0) {
                            val sfId = idMatch.groupValues[1].toIntOrNull() ?: -1
                            if (sfId >= 0) {
                                sfModes += DisplayModeOption(hz, sfId, w, h)
                            }
                        }
                    }
                }
            }

            // Pick unique native-resolution display modes (e.g. 60, 90, 120, 144 Hz at max panel resolution)
            val resolvedModes = if (sfModes.isNotEmpty()) {
                val maxW = if (nativeW > 0) nativeW else (sfModes.maxOfOrNull { it.width } ?: 0)
                val maxH = if (nativeH > 0) nativeH else (sfModes.maxOfOrNull { it.height } ?: 0)
                val filtered = sfModes.filter { it.width == maxW && it.height == maxH }
                val byHz = linkedMapOf<Int, DisplayModeOption>()
                for (m in filtered) {
                    if (!byHz.containsKey(m.hz)) byHz[m.hz] = m
                }
                byHz.values.sortedBy { it.hz }
            } else {
                _hwState.value.supportedDisplayModes
            }

            val sortedPolicies = clusters.sortedBy { it.policyName.removePrefix("policy").toIntOrNull() ?: 99 }
            val labeledClusters = assignAccurateClusterLabels(sortedPolicies)

            val next = LiveHardwareState(
                initialized = true,
                hasRoot = true,
                clusters = labeledClusters,
                coreOnline = coreOnline,
                gpu = gpuInfo,
                ramUsedGb = ramUsedGb,
                ramTotalGb = ramTotalGb,
                cpuTempC = cpuTempC,
                gpuTempC = gpuTempC,
                activeDisplayHz = activeHz,
                supportedDisplayModes = resolvedModes,
                currentFps = _hwState.value.currentFps
            )
            _hwState.value = next
            next
        }
    }

    private fun assignAccurateClusterLabels(sortedPolicies: List<CpuClusterInfo>): List<CpuClusterInfo> {
        if (sortedPolicies.isEmpty()) return sortedPolicies
        val byPerfRank = sortedPolicies.sortedWith(
            compareBy<CpuClusterInfo> { it.infoMaxKhz }
                .thenBy { it.policyName.removePrefix("policy").toIntOrNull() ?: 99 }
        )
        val tierNames = when (byPerfRank.size) {
            1 -> listOf("CPU")
            2 -> listOf("Little", "Prime")
            3 -> listOf("Little", "Big", "Prime")
            4 -> listOf("Little", "Mid", "Big", "Prime")
            else -> byPerfRank.indices.map { idx ->
                when (idx) {
                    0 -> "Little"
                    byPerfRank.lastIndex -> "Prime"
                    else -> "Big$idx"
                }
            }
        }
        val labelByPolicy = HashMap<String, String>(byPerfRank.size)
        byPerfRank.forEachIndexed { rankIdx, c ->
            val coreIds = c.relatedCpus.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
            val coreTag = when {
                coreIds.size == 1 -> "CPU ${coreIds.first()}"
                coreIds.size > 1 -> "CPU ${coreIds.first()}-${coreIds.last()}"
                else -> c.policyName
            }
            labelByPolicy[c.policyName] = "${tierNames[rankIdx]} ($coreTag)"
        }
        return sortedPolicies.map { c -> c.copy(label = labelByPolicy[c.policyName] ?: c.label) }
    }

    private fun inferClusterLabel(policyName: String, relatedCpus: String, maxKhz: Int): String {
        val coreIds = relatedCpus.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        val coreTag = when {
            coreIds.size == 1 -> "CPU ${coreIds.first()}"
            coreIds.size > 1 -> "CPU ${coreIds.first()}-${coreIds.last()}"
            else -> policyName
        }
        val tier = when {
            policyName == "policy7" || (coreIds.size == 1 && maxKhz >= 2900000) -> "Prime"
            policyName == "policy0" || maxKhz <= 2350000 -> "Little"
            policyName == "policy2" || maxKhz >= 3050000 -> "Big"
            else -> "Mid"
        }
        return "$tier ($coreTag)"
    }

    /**
     * Reads real CPU, GPU & Battery temperature in a fast single shell call (never spoofed).
     */
    suspend fun readRealPeakTempC(): Triple<Float, Float, Float> = withContext(Dispatchers.IO) {
        val battTempPath = StrVault.s(StrVault.SYS_BATT_TEMP)
        val out = Shell.cmd("""
            CT=0; GT=0; BT=0
            [ -r $battTempPath ] && BT=${'$'}(cat $battTempPath 2>/dev/null | tr -d '\r\n ')
            for tz in /sys/class/thermal/thermal_zone*; do
              [ -r "${'$'}tz/type" ] || continue
              tp=${'$'}(cat "${'$'}tz/type" 2>/dev/null | tr 'A-Z' 'a-z')
              case "${'$'}tp" in
                *socd*|*step*|*usr*|*ntc*|*vts*|*skin*|*shell*|*board*|*xo*|*quiet*|*batt*|*chg*|*pmic*|*usb*|*modem*) continue ;;
              esac
              tv=${'$'}(cat "${'$'}tz/temp" 2>/dev/null)
              case "${'$'}tv" in ''|*[!0-9-]*) continue ;; -*) continue ;; esac
              [ "${'$'}tv" -gt 1000 ] && tc=${'$'}((tv / 100)) || tc=${'$'}((tv * 10))
              [ "${'$'}tc" -lt 150 ] || [ "${'$'}tc" -gt 1250 ] && continue
              case "${'$'}tp" in
                *tsens_tz_sensor*|*cpu-*|*cpuss*|*mtktscpu*|*cpu*|*tsens*) [ "${'$'}tc" -gt "${'$'}CT" ] && CT="${'$'}tc" ;;
                *gpuss*|*gpu*) [ "${'$'}tc" -gt "${'$'}GT" ] && GT="${'$'}tc" ;;
              esac
            done
            echo "${'$'}CT ${'$'}GT ${'$'}{BT:-0}"
        """.trimIndent()).exec().out.firstOrNull().orEmpty().trim()
        val parts = out.split(Regex("\\s+"))
        val c = (parts.getOrNull(0)?.toIntOrNull() ?: 0) / 10f
        val g = (parts.getOrNull(1)?.toIntOrNull() ?: 0) / 10f
        val b = (parts.getOrNull(2)?.toIntOrNull() ?: 0) / 10f
        if (c > 0f || g > 0f) {
            _hwState.value = _hwState.value.copy(
                cpuTempC = if (c > 0f) c else _hwState.value.cpuTempC,
                gpuTempC = if (g > 0f) g else _hwState.value.gpuTempC
            )
        }
        Triple(c, g, b)
    }

    /**
     * Reads real live FPS from SurfaceFlinger layer latency across active candidate game/app layers (returns 0 if idle).
     */
    suspend fun sampleSurfaceFlingerFps(): Int = withContext(Dispatchers.IO) {
        val out = Shell.cmd("""
            NOW_NS=${'$'}(awk '/^now/{print ${'$'}3; exit}' /proc/timer_list 2>/dev/null)
            dumpsys SurfaceFlinger --list 2>/dev/null \
              | grep -E 'SurfaceView\[|\(BLAST\)' \
              | grep -v -E 'StatusBar|NavigationBar|Wallpaper|InputMethod|NotificationShade|OverlayHud|EdgeView|GameBar|Sideslide|Toast|Screenshot|Bounds for ' \
              | tail -n 6 \
              | awk '{a[NR]=${'$'}0} END{for(i=NR;i>=1;i--) print a[i]}' \
              | while IFS= read -r LAYER; do
                  [ -z "${'$'}LAYER" ] && continue
                  FPS=${'$'}(dumpsys SurfaceFlinger --latency "${'$'}LAYER" 2>/dev/null | awk -v now="${'$'}{NOW_NS:-0}" '
                    NR==1 { next }
                    NF==3 && ${'$'}2 > 0 && ${'$'}2 < 9223372036854775807 {
                      if (now > 0 && (now - ${'$'}2) > 3000000000) next;
                      if (first == 0) first = ${'$'}2;
                      last = ${'$'}2;
                      cnt++;
                    }
                    END {
                      if (cnt >= 4 && last > first) {
                        fps = (cnt - 1) * 1000000000.0 / (last - first);
                        if (fps >= 1 && fps <= 240) printf "%d\n", int(fps + 0.5);
                      }
                    }')
                  if [ -n "${'$'}FPS" ] && [ "${'$'}FPS" -gt 0 ] 2>/dev/null; then
                    echo "${'$'}FPS"
                    break
                  fi
                done
        """.trimIndent()).exec().out.firstOrNull()?.trim()?.toIntOrNull() ?: 0
        _hwState.value = _hwState.value.copy(currentFps = out)
        out
    }

    // =========================================================================
    // Original CPU/GPU Backup & Restore (FT CPU MAX Style — Manual Snapshot)
    // =========================================================================

    fun hasOriginalBackup(context: Context): Boolean =
        !context.applicationContext.getSharedPreferences(PREF_BACKUP, Context.MODE_PRIVATE)
            .getString("snapshot_json", "").isNullOrEmpty()

    fun getOriginalBackupSummary(context: Context): String {
        val raw = context.applicationContext.getSharedPreferences(PREF_BACKUP, Context.MODE_PRIVATE)
            .getString("snapshot_json", "").orEmpty()
        if (raw.isEmpty()) return context.getString(R.string.backup_none_saved)
        return runCatching {
            val jo = JSONObject(raw)
            val ts = jo.optLong("createdAt", 0L)
            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ts))
            val sb = StringBuilder()
            sb.appendLine("Saved: $dateStr")
            val arr = jo.optJSONArray("clusters")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONObject(i)
                    sb.appendLine("${c.optString("label")}: ${c.optInt("minKhz") / 1000}-${c.optInt("maxKhz") / 1000} MHz (${c.optString("gov")})")
                }
            }
            val g = jo.optJSONObject("gpu")
            if (g != null && g.optBoolean("available", false)) {
                sb.appendLine("GPU: ${g.optInt("minMhz")}-${g.optInt("maxMhz")} MHz (${g.optString("gov")})")
            }
            sb.toString().trim()
        }.getOrElse { "Backup available" }
    }

    suspend fun saveOriginalBackup(context: Context): Boolean = withContext(Dispatchers.IO) {
        val st = scanHardware(includeDisplayModes = false)
        if (!st.hasRoot || st.clusters.isEmpty()) return@withContext false
        val jo = JSONObject()
        jo.put("version", 1)
        jo.put("createdAt", System.currentTimeMillis())
        val arr = JSONArray()
        for (c in st.clusters) {
            val stockGov = when {
                c.governor != "performance" && c.governor.isNotBlank() -> c.governor
                "walt" in c.availGovernors -> "walt"
                "schedutil" in c.availGovernors -> "schedutil"
                else -> c.availGovernors.firstOrNull { it != "performance" } ?: "schedutil"
            }
            arr.put(JSONObject().apply {
                put("policy", c.policyName)
                put("label", c.label)
                put("minKhz", c.infoMinKhz)
                put("maxKhz", c.infoMaxKhz)
                put("gov", stockGov)
            })
        }
        jo.put("clusters", arr)
        jo.put("gpu", JSONObject().apply {
            put("available", st.gpu.available)
            put("minMhz", st.gpu.hwMinMhz)
            put("maxMhz", st.gpu.hwMaxMhz)
            put("gov", if (st.gpu.governor == "performance") "msm-adreno-tz" else st.gpu.governor)
        })
        context.applicationContext.getSharedPreferences(PREF_BACKUP, Context.MODE_PRIVATE)
            .edit().putString("snapshot_json", jo.toString()).apply()
        ActivityLog.add("Backup", "Saved stock CPU/GPU snapshot (${st.clusters.size} clusters)")
        true
    }

    suspend fun restoreOriginalBackup(context: Context): Boolean = withContext(Dispatchers.IO) {
        val raw = context.applicationContext.getSharedPreferences(PREF_BACKUP, Context.MODE_PRIVATE)
            .getString("snapshot_json", "").orEmpty()
        if (raw.isEmpty()) {
            return@withContext stopAllAndRestoreStock()
        }
        ioMutex.withLock {
            runCatching {
                val jo = JSONObject(raw)
                val sb = StringBuilder()
                appendThermalRestoreCommands(sb)
                val msmPerf = StrVault.s(StrVault.SYS_MSM_PERF)
                val msmPerfMod = "/sys/module/msm_performance/parameters/cpu_max_freq"
                val cpuBase = StrVault.s(StrVault.SYS_CPUFREQ)
                sb.appendLine("chmod 0664 $msmPerf $msmPerfMod 2>/dev/null || true")
                sb.appendLine("printf '0:2147483647 1:2147483647 2:2147483647 3:2147483647 4:2147483647 5:2147483647 6:2147483647 7:2147483647' > $msmPerf 2>/dev/null || true")
                sb.appendLine("printf '0:2147483647 1:2147483647 2:2147483647 3:2147483647 4:2147483647 5:2147483647 6:2147483647 7:2147483647' > $msmPerfMod 2>/dev/null || true")
                val arr = jo.optJSONArray("clusters")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val c = arr.getJSONObject(i)
                        val pol = c.optString("policy")
                        val mn = c.optInt("minKhz")
                        val mx = c.optInt("maxKhz")
                        val gov = c.optString("gov", "walt")
                        val p = "$cpuBase/$pol"
                        sb.appendLine("chmod 0664 $p/scaling_governor $p/scaling_min_freq $p/scaling_max_freq 2>/dev/null || true")
                        sb.appendLine("printf '%s' '$gov' > $p/scaling_governor 2>/dev/null || true")
                        sb.appendLine("printf '%s' '$mx' > $p/scaling_max_freq 2>/dev/null || true")
                        sb.appendLine("printf '%s' '$mn' > $p/scaling_min_freq 2>/dev/null || true")
                    }
                }
                appendGpuRestoreCommands(sb)
                val g = jo.optJSONObject("gpu")
                if (g != null && g.optBoolean("available", false)) {
                    val savedGov = g.optString("gov", "")
                    val savedMinMhz = g.optInt("minMhz", 0)
                    val savedMaxMhz = g.optInt("maxMhz", 0)
                    if (_hwState.value.gpu.vendor == "Adreno") {
                        val kgsl = StrVault.s(StrVault.SYS_KGSL)
                        if (savedGov.matches(Regex("[a-zA-Z0-9_-]+"))) {
                            sb.appendLine("printf '%s' '$savedGov' > $kgsl/devfreq/governor 2>/dev/null || true")
                        }
                        if (savedMaxMhz > 0) {
                            val maxHz = savedMaxMhz.toLong() * 1_000_000L
                            sb.appendLine("printf '%s' '$maxHz' > $kgsl/max_gpuclk 2>/dev/null || true")
                            sb.appendLine("printf '%s' '$maxHz' > $kgsl/devfreq/max_freq 2>/dev/null || true")
                        }
                        if (savedMinMhz > 0) {
                            val minHz = savedMinMhz.toLong() * 1_000_000L
                            sb.appendLine("printf '%s' '$minHz' > $kgsl/devfreq/min_freq 2>/dev/null || true")
                        }
                    }
                }
                appendCoreAndCpusetRestoreCommands(sb)
                sb.appendLine("rm -f $MANUAL_STATE_ENV 2>/dev/null || true")
                Shell.cmd(sb.toString()).exec()
                _manualActive.value = false
                _thermalBypassActive.value = false
                _thermalCutoffTripped.value = false
                _activeManualSpec.value = null
                ActivityLog.add("Backup", "Restored CPU/GPU snapshot and stock thermals")
                true
            }.getOrElse { false }
        }
    }

    // =========================================================================
    // Manual CPU / GPU / Core / CPUSET / Thermal Bypass Control
    // =========================================================================

    suspend fun applyManualTuning(spec: ManualTuningSpec): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (IntegrityGuard.isTampered(null)) return@withLock false
            val shell = runCatching { Shell.getShell() }.getOrNull()
            if (shell == null || !shell.isRoot) return@withLock false

            _activeManualSpec.value = spec
            _thermalCutoffTripped.value = false
            val ok = applyManualSpecLocked(spec, reApplyThermal = true)
            if (ok) {
                _manualActive.value = true
                _thermalBypassActive.value = spec.thermalBypass
                ActivityLog.add(
                    "Manual",
                    "Applied manual tuning (${spec.clusters.size} clusters, GPU ${spec.gpuMinMhz}-${spec.gpuMaxMhz}MHz, thermalBypass=${spec.thermalBypass}, cutoff=${spec.thermalCutoffC}°C)"
                )
            }
            ok
        }
    }

    /** Called periodically by ManualTuningService to hold bounds against system overrides without extra spam. */
    suspend fun reinforceActiveManualLocked(): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (_thermalCutoffTripped.value) return@withLock false
            val spec = _activeManualSpec.value
            if (spec != null) {
                return@withLock applyManualSpecLocked(spec, reApplyThermal = _thermalBypassActive.value)
            }
            if (_thermalBypassActive.value) {
                val sb = StringBuilder()
                appendThermalDisableCommands(sb)
                appendManualStateMarker(sb, manualCpuGpu = false, manualThermal = true)
                return@withLock Shell.cmd(sb.toString()).exec().isSuccess
            }
            false
        }
    }

    private fun appendManualStateMarker(sb: StringBuilder, manualCpuGpu: Boolean, manualThermal: Boolean) {
        if (!manualCpuGpu && !manualThermal) {
            sb.appendLine("rm -f $MANUAL_STATE_ENV 2>/dev/null || true")
        } else {
            val cg = if (manualCpuGpu) 1 else 0
            val th = if (manualThermal) 1 else 0
            sb.appendLine("printf 'MANUAL_CPU_GPU=%d\\nMANUAL_THERMAL_BYPASS=%d\\n' $cg $th > $MANUAL_STATE_ENV 2>/dev/null && chmod 0644 $MANUAL_STATE_ENV 2>/dev/null || true")
        }
    }

    private fun applyManualSpecLocked(spec: ManualTuningSpec, reApplyThermal: Boolean): Boolean {
        val sb = StringBuilder()

        if ((spec.thermalBypass || _thermalBypassActive.value) && reApplyThermal) {
            appendThermalDisableCommands(sb)
        } else if (!spec.thermalBypass && _thermalBypassActive.value && reApplyThermal) {
            appendThermalRestoreCommands(sb)
        }
        appendManualStateMarker(sb, manualCpuGpu = true, manualThermal = spec.thermalBypass || _thermalBypassActive.value)

        // Uncap Qualcomm msm_performance ceiling so manual Max MHz actually applies
        val msmPerf = StrVault.s(StrVault.SYS_MSM_PERF)
        val msmPerfMod = "/sys/module/msm_performance/parameters/cpu_max_freq"
        val cpuBase = StrVault.s(StrVault.SYS_CPUFREQ)
        sb.appendLine("chmod 0664 $msmPerf $msmPerfMod 2>/dev/null || true")
        sb.appendLine("printf '0:2147483647 1:2147483647 2:2147483647 3:2147483647 4:2147483647 5:2147483647 6:2147483647 7:2147483647' > $msmPerf 2>/dev/null || true")
        sb.appendLine("printf '0:2147483647 1:2147483647 2:2147483647 3:2147483647 4:2147483647 5:2147483647 6:2147483647 7:2147483647' > $msmPerfMod 2>/dev/null || true")

        // CPU clusters (safe min/max order: raise max first, lower min first)
        for (c in spec.clusters) {
            val p = "$cpuBase/${c.policyName}"
            val mn = c.minKhz.coerceAtLeast(300000)
            val mx = c.maxKhz.coerceAtLeast(mn)
            sb.appendLine("chmod 0664 $p/scaling_governor $p/scaling_min_freq $p/scaling_max_freq 2>/dev/null || true")
            if (c.governor.matches(Regex("[a-zA-Z0-9_-]+"))) {
                sb.appendLine("printf '%s' '${c.governor}' > $p/scaling_governor 2>/dev/null || true")
            }
            sb.appendLine("printf '%s' '$mx' > $p/scaling_max_freq 2>/dev/null || true")
            sb.appendLine("printf '%s' '$mn' > $p/scaling_min_freq 2>/dev/null || true")
            sb.appendLine("printf '%s' '$mx' > $p/scaling_max_freq 2>/dev/null || true")
        }

        // GPU manual bounds (Qualcomm Adreno KGSL or MediaTek Mali / gpufreqv2)
        val gpuState = _hwState.value.gpu
        if (gpuState.available && spec.gpuMaxMhz > 0) {
            if (gpuState.vendor == "Adreno") {
                val kgsl = StrVault.s(StrVault.SYS_KGSL)
                val hwMinHz = gpuState.hwMinMhz.toLong() * 1_000_000L
                val hwMaxHz = gpuState.hwMaxMhz.coerceAtLeast(gpuState.hwMinMhz).toLong() * 1_000_000L
                val minHz = spec.gpuMinMhz.coerceAtLeast(gpuState.hwMinMhz).toLong() * 1_000_000L
                val maxHz = spec.gpuMaxMhz.coerceAtLeast(spec.gpuMinMhz).toLong() * 1_000_000L
                val descFreqs = gpuState.availFreqsMhz.sortedDescending()
                val lowestLvl = (descFreqs.size - 1).coerceAtLeast(0)
                val maxLvl = descFreqs.indexOfFirst { it <= spec.gpuMaxMhz }.let { if (it < 0) 0 else it }
                val minLvl = descFreqs.indexOfLast { it >= spec.gpuMinMhz }.let { if (it < 0) lowestLvl else it }.coerceAtLeast(maxLvl)

                sb.appendLine("chmod 0664 $kgsl/thermal_pwrlevel $kgsl/throttling $kgsl/min_pwrlevel $kgsl/max_pwrlevel $kgsl/default_pwrlevel $kgsl/max_gpuclk $kgsl/force_no_nap $kgsl/devfreq/governor $kgsl/devfreq/min_freq $kgsl/devfreq/max_freq 2>/dev/null || true")
                sb.appendLine("printf '0' > $kgsl/thermal_pwrlevel 2>/dev/null || true")
                // Widen pwrlevel & devfreq bounds FIRST so kernel KGSL never rejects transitions with -EINVAL
                sb.appendLine("printf '%s' '$lowestLvl' > $kgsl/min_pwrlevel 2>/dev/null || true")
                sb.appendLine("printf '0' > $kgsl/max_pwrlevel 2>/dev/null || true")
                sb.appendLine("printf '%s' '$maxLvl' > $kgsl/max_pwrlevel 2>/dev/null || true")
                sb.appendLine("printf '%s' '$minLvl' > $kgsl/min_pwrlevel 2>/dev/null || true")
                sb.appendLine("printf '%s' '$maxLvl' > $kgsl/default_pwrlevel 2>/dev/null || true")
                sb.appendLine("printf '%s' '$hwMaxHz' > $kgsl/max_gpuclk 2>/dev/null || true")
                sb.appendLine("printf '%s' '$hwMaxHz' > $kgsl/devfreq/max_freq 2>/dev/null || true")
                sb.appendLine("printf '%s' '$hwMinHz' > $kgsl/devfreq/min_freq 2>/dev/null || true")
                sb.appendLine("printf '%s' '$maxHz' > $kgsl/max_gpuclk 2>/dev/null || true")
                sb.appendLine("printf '%s' '$maxHz' > $kgsl/devfreq/max_freq 2>/dev/null || true")
                sb.appendLine("printf '%s' '$minHz' > $kgsl/devfreq/min_freq 2>/dev/null || true")
                if (spec.gpuForceOn) {
                    sb.appendLine("printf '0' > $kgsl/throttling 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/bus_split 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/force_clk_on 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/force_no_nap 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/force_bus_on 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/force_rail_on 2>/dev/null || true")
                    sb.appendLine("printf '3' > $kgsl/devfreq/adrenoboost 2>/dev/null || true")
                } else {
                    sb.appendLine("printf '0' > $kgsl/force_clk_on 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/force_no_nap 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/force_bus_on 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/force_rail_on 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/bus_split 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/throttling 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/devfreq/adrenoboost 2>/dev/null || true")
                }
            } else if (gpuState.devfreqPath.isNotEmpty()) {
                val df = gpuState.devfreqPath
                val boost = if (spec.gpuForceOn) "1" else "0"
                sb.appendLine("printf '%s' '$boost' > /sys/module/ged/parameters/ged_boost_enable 2>/dev/null || true")
                sb.appendLine("printf '%s' '$boost' > /sys/module/ged/parameters/gpu_boost_enable 2>/dev/null || true")
                sb.appendLine("printf '%s' '$boost' > /sys/module/ged/parameters/gx_boost_on 2>/dev/null || true")
                sb.appendLine("chmod 0664 $df/min_freq $df/max_freq 2>/dev/null || true")
                sb.appendLine("RAW_MAX=${'$'}(cat $df/available_frequencies 2>/dev/null | tr ' ' '\\n' | sort -nr | head -n 1)")
                sb.appendLine("SCALE=1000000; [ -n \"${'$'}RAW_MAX\" ] && [ \"${'$'}RAW_MAX\" -lt 10000000 ] 2>/dev/null && SCALE=1000")
                sb.appendLine("MIN_F=${'$'}(( ${spec.gpuMinMhz.coerceAtLeast(gpuState.hwMinMhz)} * SCALE ))")
                sb.appendLine("MAX_F=${'$'}(( ${spec.gpuMaxMhz.coerceAtLeast(spec.gpuMinMhz)} * SCALE ))")
                sb.appendLine("printf '%s' \"${'$'}MAX_F\" > $df/max_freq 2>/dev/null || true")
                sb.appendLine("printf '%s' \"${'$'}MIN_F\" > $df/min_freq 2>/dev/null || true")
                sb.appendLine("printf '%s' \"${'$'}MAX_F\" > $df/max_freq 2>/dev/null || true")
            }
        }

        // CPUSET allocation (e.g., Snapdragon 8 Gen 3 tip: reserve Prime+Big for Top-App, Little for Background)
        when (spec.cpusetPreset) {
            "sd8g3_gaming" -> {
                sb.appendLine("printf '2-7' > /dev/cpuset/top-app/cpus 2>/dev/null || true")
                sb.appendLine("printf '0-6' > /dev/cpuset/foreground/cpus 2>/dev/null || true")
                sb.appendLine("printf '0-1' > /dev/cpuset/background/cpus 2>/dev/null || true")
                sb.appendLine("printf '0-1' > /dev/cpuset/system-background/cpus 2>/dev/null || true")
            }
            "extreme_all" -> {
                sb.appendLine("printf '0-7' > /dev/cpuset/top-app/cpus 2>/dev/null || true")
                sb.appendLine("printf '0-7' > /dev/cpuset/foreground/cpus 2>/dev/null || true")
                sb.appendLine("printf '0-1' > /dev/cpuset/background/cpus 2>/dev/null || true")
                sb.appendLine("printf '0-1' > /dev/cpuset/system-background/cpus 2>/dev/null || true")
            }
            else -> {
                if (reApplyThermal) appendCoreAndCpusetRestoreCommands(sb, includeCores = false)
            }
        }

        return Shell.cmd(sb.toString()).exec().isSuccess
    }

    /** Standalone toggle for Manual Thermal Limit Bypass (immediately applies & activates emergency watchdog). */
    suspend fun setThermalBypassStandalone(enable: Boolean, cutoffC: Int): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (IntegrityGuard.isTampered(null)) return@withLock false
            val sb = StringBuilder()
            if (enable) {
                appendThermalDisableCommands(sb)
            } else {
                appendThermalRestoreCommands(sb)
            }
            appendManualStateMarker(sb, manualCpuGpu = _manualActive.value, manualThermal = enable)
            Shell.cmd(sb.toString()).exec()
            _thermalBypassActive.value = enable
            _thermalCutoffTripped.value = false
            val cur = _activeManualSpec.value
            if (cur != null) {
                _activeManualSpec.value = cur.copy(thermalBypass = enable, thermalCutoffC = cutoffC)
            }
            ActivityLog.add("Thermal", if (enable) "Thermal limit disabled (cutoff ${cutoffC}°C)" else "Stock thermal control restored")
            true
        }
    }

    /**
     * Mandatory Real-Temp Emergency Cutoff (triggered by ManualTuningService when peak CPU/GPU >= cutoffC).
     * Immediately restores all thermal zones/daemons and halves CPU & GPU max clocks safely!
     */
    suspend fun triggerThermalEmergencyCutoff(peakC: Float, cutoffC: Int) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            _thermalCutoffTripped.value = true
            _thermalBypassActive.value = false
            val sb = StringBuilder()
            appendThermalRestoreCommands(sb)
            for (c in _hwState.value.clusters) {
                val halfKhz = ((c.infoMaxKhz / 2).coerceAtLeast(c.infoMinKhz))
                val targetKhz = c.availFreqsKhz.lastOrNull { it <= halfKhz } ?: c.infoMinKhz
                val p = "/sys/devices/system/cpu/cpufreq/${c.policyName}"
                sb.appendLine("chmod 0664 $p/scaling_governor $p/scaling_min_freq $p/scaling_max_freq 2>/dev/null || true")
                sb.appendLine("printf 'walt' > $p/scaling_governor 2>/dev/null || printf 'schedutil' > $p/scaling_governor 2>/dev/null || true")
                sb.appendLine("printf '%s' '${c.infoMinKhz}' > $p/scaling_min_freq 2>/dev/null || true")
                sb.appendLine("printf '%s' '$targetKhz' > $p/scaling_max_freq 2>/dev/null || true")
            }
            val g = _hwState.value.gpu
            if (g.available && g.availFreqsMhz.isNotEmpty()) {
                val halfMhz = (g.hwMaxMhz / 2).coerceAtLeast(g.hwMinMhz)
                val safeMhz = g.availFreqsMhz.lastOrNull { it <= halfMhz } ?: g.hwMinMhz
                if (g.vendor == "Adreno") {
                    val kgsl = StrVault.s(StrVault.SYS_KGSL)
                    val descFreqs = g.availFreqsMhz.sortedDescending()
                    val lowestLvl = (descFreqs.size - 1).coerceAtLeast(0)
                    val safeLvl = descFreqs.indexOfFirst { it <= safeMhz }.let { if (it < 0) lowestLvl else it }
                    val hwMinHz = g.hwMinMhz.toLong() * 1_000_000L
                    val safeHz = safeMhz.toLong() * 1_000_000L
                    sb.appendLine("chmod 0664 $kgsl/thermal_pwrlevel $kgsl/throttling $kgsl/min_pwrlevel $kgsl/max_pwrlevel $kgsl/default_pwrlevel $kgsl/max_gpuclk $kgsl/force_no_nap $kgsl/devfreq/governor $kgsl/devfreq/min_freq $kgsl/devfreq/max_freq 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/force_clk_on 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/force_bus_on 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/force_rail_on 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/force_no_nap 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/bus_split 2>/dev/null || true")
                    sb.appendLine("printf '1' > $kgsl/throttling 2>/dev/null || true")
                    sb.appendLine("printf '0' > $kgsl/devfreq/adrenoboost 2>/dev/null || true")
                    sb.appendLine("printf 'msm-adreno-tz' > $kgsl/devfreq/governor 2>/dev/null || true")
                    sb.appendLine("printf '%s' '$lowestLvl' > $kgsl/min_pwrlevel 2>/dev/null || true")
                    sb.appendLine("printf '%s' '$safeLvl' > $kgsl/max_pwrlevel 2>/dev/null || true")
                    sb.appendLine("printf '%s' '$lowestLvl' > $kgsl/default_pwrlevel 2>/dev/null || true")
                    sb.appendLine("printf '%s' '$hwMinHz' > $kgsl/devfreq/min_freq 2>/dev/null || true")
                    sb.appendLine("printf '%s' '$safeHz' > $kgsl/max_gpuclk 2>/dev/null || true")
                    sb.appendLine("printf '%s' '$safeHz' > $kgsl/devfreq/max_freq 2>/dev/null || true")
                } else {
                    sb.appendLine("printf -- '-1' > /proc/gpufreqv2/fix_target_opp_index 2>/dev/null || true")
                    sb.appendLine("printf '0' > /proc/gpufreq/gpufreq_opp_freq 2>/dev/null || true")
                    sb.appendLine("printf '0' > /sys/module/ged/parameters/ged_boost_enable 2>/dev/null || true")
                    sb.appendLine("printf '0' > /sys/module/ged/parameters/gpu_boost_enable 2>/dev/null || true")
                    sb.appendLine("printf '0' > /sys/module/ged/parameters/gx_boost_on 2>/dev/null || true")
                    if (g.devfreqPath.isNotEmpty()) {
                        val df = g.devfreqPath
                        sb.appendLine("chmod 0664 $df/governor $df/min_freq $df/max_freq 2>/dev/null || true")
                        sb.appendLine("printf 'simple_ondemand' > $df/governor 2>/dev/null || true")
                        sb.appendLine("RAW_MAX=${'$'}(cat $df/available_frequencies 2>/dev/null | tr ' ' '\\n' | sort -nr | head -n 1)")
                        sb.appendLine("SCALE=1000000; [ -n \"${'$'}RAW_MAX\" ] && [ \"${'$'}RAW_MAX\" -lt 10000000 ] 2>/dev/null && SCALE=1000")
                        sb.appendLine("printf '%s' \"${'$'}(( ${g.hwMinMhz} * SCALE ))\" > $df/min_freq 2>/dev/null || true")
                        sb.appendLine("printf '%s' \"${'$'}(( $safeMhz * SCALE ))\" > $df/max_freq 2>/dev/null || true")
                    }
                }
            }
            appendManualStateMarker(sb, manualCpuGpu = false, manualThermal = false)
            Shell.cmd(sb.toString()).exec()
            ActivityLog.add("SAFETY", "Emergency thermal cutoff at ${String.format(Locale.US, "%.1f", peakC)}°C (limit ${cutoffC}°C)! Restored thermals & halved clocks.")
        }
    }

    /** Toggle individual CPU core online/offline (CPU 0 is strictly protected and can never be offlined). */
    suspend fun setCoreOnline(coreIndex: Int, online: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (coreIndex <= 0 || coreIndex > 7) return@withContext false
        ioMutex.withLock {
            val v = if (online) "1" else "0"
            Shell.cmd("chmod 0644 /sys/devices/system/cpu/cpu$coreIndex/online 2>/dev/null; printf '$v' > /sys/devices/system/cpu/cpu$coreIndex/online 2>/dev/null").exec()
            val updated = _hwState.value.coreOnline.toMutableList()
            if (coreIndex < updated.size) updated[coreIndex] = online
            _hwState.value = _hwState.value.copy(coreOnline = updated)
            ActivityLog.add("CPU", "Core $coreIndex -> ${if (online) "ONLINE" else "OFFLINE"}")
            true
        }
    }

    // =========================================================================
    // RAM / DDR / UFS / Linux VM Acceleration (With Original Backup & Restore)
    // =========================================================================

    suspend fun applyRamUfsProfile(context: Context, profile: String): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val prefs = context.applicationContext.getSharedPreferences(PREF_RAM_ORIG, Context.MODE_PRIVATE)
            if (!prefs.contains("saved")) {
                val orig = Shell.cmd("""
                    echo "swappiness=${'$'}(cat /proc/sys/vm/swappiness 2>/dev/null)"
                    echo "vfs=${'$'}(cat /proc/sys/vm/vfs_cache_pressure 2>/dev/null)"
                    echo "dirty=${'$'}(cat /proc/sys/vm/dirty_ratio 2>/dev/null)"
                    echo "dirty_bg=${'$'}(cat /proc/sys/vm/dirty_background_ratio 2>/dev/null)"
                    echo "ra=${'$'}(cat /sys/block/sda/queue/read_ahead_kb 2>/dev/null)"
                    echo "nr=${'$'}(cat /sys/block/sda/queue/nr_requests 2>/dev/null)"
                """.trimIndent()).exec().out
                val ed = prefs.edit().putBoolean("saved", true)
                for (l in orig) {
                    val idx = l.indexOf('=')
                    if (idx > 0) ed.putString(l.substring(0, idx), l.substring(idx + 1).trim())
                }
                ed.apply()
            }

            if (profile == "stock") {
                val sw = prefs.getString("swappiness", "60") ?: "60"
                val vfs = prefs.getString("vfs", "100") ?: "100"
                val dr = prefs.getString("dirty", "30") ?: "30"
                val dbg = prefs.getString("dirty_bg", "10") ?: "10"
                val ra = prefs.getString("ra", "128") ?: "128"
                val nr = prefs.getString("nr", "128") ?: "128"
                Shell.cmd("""
                    printf '%s' '$sw' > /proc/sys/vm/swappiness 2>/dev/null || true
                    printf '%s' '$vfs' > /proc/sys/vm/vfs_cache_pressure 2>/dev/null || true
                    printf '%s' '$dr' > /proc/sys/vm/dirty_ratio 2>/dev/null || true
                    printf '%s' '$dbg' > /proc/sys/vm/dirty_background_ratio 2>/dev/null || true
                    for u in /sys/devices/platform/soc/*/*ufshc*/clkscale_enable /sys/devices/platform/soc/*.ufshc/clkscale_enable /sys/bus/platform/drivers/ufshcd*/*/clkscale_enable; do [ -f "${'$'}u" ] && printf '1' > "${'$'}u" 2>/dev/null; done
                    for q in /sys/block/sda/queue /sys/block/sdb/queue /sys/block/sdc/queue; do
                      [ -d "${'$'}q" ] || continue
                      printf '%s' '$ra' > "${'$'}q/read_ahead_kb" 2>/dev/null || true
                      printf '%s' '$nr' > "${'$'}q/nr_requests" 2>/dev/null || true
                      printf '1' > "${'$'}q/iostats" 2>/dev/null || true
                    done
                    for cg in /dev/cpuctl/top-app /sys/fs/cgroup/top-app; do
                      [ -d "${'$'}cg" ] || continue
                      printf '0' > "${'$'}cg/cpu.uclamp.min" 2>/dev/null || true
                      printf '0' > "${'$'}cg/cpu.uclamp.latency_sensitive" 2>/dev/null || true
                    done
                """.trimIndent()).exec()
                _activeRamProfile.value = "stock"
                ActivityLog.add("RAM/UFS", "Restored stock RAM, UFS & VM parameters")
                return@withLock true
            }

            val cfg = when (profile) {
                "max_load" -> arrayOf("5", "30", "30", "10", "2048", "512", "80", "0")
                "gaming" -> arrayOf("15", "50", "20", "10", "1024", "256", "50", "0")
                else -> arrayOf("40", "75", "20", "10", "512", "128", "20", "1")
            }
            val sw = cfg[0]; val vfs = cfg[1]; val dr = cfg[2]; val dbg = cfg[3]
            val ra = cfg[4]; val nr = cfg[5]; val uclamp = cfg[6]; val clkscale = cfg[7]
            Shell.cmd("""
                printf '%s' '$sw' > /proc/sys/vm/swappiness 2>/dev/null || true
                printf '%s' '$vfs' > /proc/sys/vm/vfs_cache_pressure 2>/dev/null || true
                printf '%s' '$dr' > /proc/sys/vm/dirty_ratio 2>/dev/null || true
                printf '%s' '$dbg' > /proc/sys/vm/dirty_background_ratio 2>/dev/null || true
                for u in /sys/devices/platform/soc/*/*ufshc*/clkscale_enable /sys/devices/platform/soc/*.ufshc/clkscale_enable /sys/bus/platform/drivers/ufshcd*/*/clkscale_enable; do [ -f "${'$'}u" ] && printf '%s' '$clkscale' > "${'$'}u" 2>/dev/null; done
                for q in /sys/block/sda/queue /sys/block/sdb/queue /sys/block/sdc/queue; do
                  [ -d "${'$'}q" ] || continue
                  printf '%s' '$ra' > "${'$'}q/read_ahead_kb" 2>/dev/null || true
                  printf '%s' '$nr' > "${'$'}q/nr_requests" 2>/dev/null || true
                  printf '0' > "${'$'}q/iostats" 2>/dev/null || true
                done
                for cg in /dev/cpuctl/top-app /sys/fs/cgroup/top-app; do
                  [ -d "${'$'}cg" ] || continue
                  printf '%s' '$uclamp' > "${'$'}cg/cpu.uclamp.min" 2>/dev/null || true
                  printf 'max' > "${'$'}cg/cpu.uclamp.max" 2>/dev/null || true
                  printf '1' > "${'$'}cg/cpu.uclamp.latency_sensitive" 2>/dev/null || true
                done
            """.trimIndent()).exec()
            _activeRamProfile.value = profile
            ActivityLog.add("RAM/UFS", "Applied $profile profile (swap=$sw, ra=${ra}KB, uclamp=$uclamp%)")
            true
        }
    }

    suspend fun reclaimPageCache(): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (IntegrityGuard.isTampered(null)) return@withLock false
            val dropNode = StrVault.s(StrVault.PROC_DROP_CACHES)
            val ok = Shell.cmd("sync && printf '3' > $dropNode 2>/dev/null").exec().isSuccess
            ActivityLog.add("RAM", "Reclaimed idle Linux page cache")
            ok
        }
    }

    // =========================================================================
    // Display Refresh Rate Unlock (Runtime-Only SurfaceFlinger + Settings)
    // =========================================================================

    suspend fun applyDisplayRefreshRate(hz: Int): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (hz <= 0) {
                val maxHz = _hwState.value.supportedDisplayModes.maxOfOrNull { it.hz } ?: 0
                val peakCmd = if (maxHz > 0) {
                    "settings put system peak_refresh_rate ${maxHz}.0 2>/dev/null || true"
                } else {
                    "settings delete system peak_refresh_rate 2>/dev/null || true"
                }
                Shell.cmd("""
                    settings delete system min_refresh_rate 2>/dev/null || true
                    settings delete system user_refresh_rate 2>/dev/null || true
                    $peakCmd
                    settings put global vivo_screen_refresh_rate_mode 1 2>/dev/null || true
                    cmd display set-match-content-frame-rate-pref 1 2>/dev/null || true
                    cmd display clear-user-preferred-display-mode 2>/dev/null || true
                    service call SurfaceFlinger 1035 i32 -1 >/dev/null 2>&1 || true
                """.trimIndent()).exec()
                _activeDisplayHzLock.value = 0
                ActivityLog.add("Display", "Refresh rate restored to Auto (dynamic)")
                return@withLock true
            }

            val mode = _hwState.value.supportedDisplayModes.minByOrNull { kotlin.math.abs(it.hz - hz) }
            val sfCmd = if (mode != null) {
                "cmd display set-user-preferred-display-mode ${mode.width} ${mode.height} ${mode.hz} 2>/dev/null || true\n" +
                    "service call SurfaceFlinger 1035 i32 ${mode.sfModeId} >/dev/null 2>&1 || true"
            } else ""

            Shell.cmd("""
                settings put system peak_refresh_rate ${hz}.0 2>/dev/null || true
                settings put system min_refresh_rate ${hz}.0 2>/dev/null || true
                settings put system user_refresh_rate ${hz} 2>/dev/null || true
                settings put global vivo_screen_refresh_rate_mode ${hz} 2>/dev/null || true
                cmd display set-match-content-frame-rate-pref 2 2>/dev/null || true
                $sfCmd
            """.trimIndent()).exec()
            _activeDisplayHzLock.value = hz
            _hwState.value = _hwState.value.copy(activeDisplayHz = hz)
            ActivityLog.add("Display", "Locked display refresh rate to ${hz} Hz (sfMode=${mode?.sfModeId ?: "auto"})")
            true
        }
    }

    /** Runtime-only SurfaceFlinger color saturation (1.0 = stock). Reverts automatically on reboot. */
    suspend fun applyDisplaySaturation(value: Float): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val clamped = value.coerceIn(0.8f, 1.5f)
            val fmt = String.format(Locale.US, "%.2f", clamped)
            Shell.cmd("service call SurfaceFlinger 1022 f $fmt >/dev/null 2>&1 || true").exec()
            _saturation.value = clamped
            ActivityLog.add("Display", "Color saturation set to ${fmt}x")
            true
        }
    }

    /**
     * Runtime-only Vivo/OriginOS Touch Responsiveness & Sampling Rate Boost.
     * Never writes to /system or /vendor; safe on temporary root.
     */
    suspend fun applyTouchBoostTier(tier: String): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val cmd = when (tier) {
                "ultra" -> """
                    settings put system vts_game_para_adjust "1,7,7,7" 2>/dev/null || true
                    settings put global game_memc_request_touch_rate 300 2>/dev/null || true
                    setprop sys.input.resample.latency 0 2>/dev/null || true
                    setprop debug.vendor.perf.smart_touch 1 2>/dev/null || true
                    setprop debug.vendor.perf.smart_touch.move 1 2>/dev/null || true
                    [ -w /proc/touchpanel/game_switch_enable ] && printf '1' > /proc/touchpanel/game_switch_enable 2>/dev/null || true
                """.trimIndent()
                "esports" -> """
                    settings put system vts_game_para_adjust "1,5,5,5" 2>/dev/null || true
                    settings put global game_memc_request_touch_rate 240 2>/dev/null || true
                    setprop sys.input.resample.latency 1 2>/dev/null || true
                    setprop debug.vendor.perf.smart_touch 1 2>/dev/null || true
                    setprop debug.vendor.perf.smart_touch.move 1 2>/dev/null || true
                """.trimIndent()
                else -> """
                    settings put system vts_game_para_adjust "0,3,3,3" 2>/dev/null || true
                    settings put global game_memc_request_touch_rate 0 2>/dev/null || true
                    resetprop -d sys.input.resample.latency 2>/dev/null || setprop sys.input.resample.latency "" 2>/dev/null || true
                    resetprop -d debug.vendor.perf.smart_touch 2>/dev/null || setprop debug.vendor.perf.smart_touch "" 2>/dev/null || true
                    resetprop -d debug.vendor.perf.smart_touch.move 2>/dev/null || setprop debug.vendor.perf.smart_touch.move "" 2>/dev/null || true
                    [ -w /proc/touchpanel/game_switch_enable ] && printf '0' > /proc/touchpanel/game_switch_enable 2>/dev/null || true
                """.trimIndent()
            }
            Shell.cmd(cmd).exec()
            _activeTouchTier.value = tier
            ActivityLog.add("Touch", "Touch boost tier -> $tier")
            true
        }
    }

    // =========================================================================
    // One-Tap Global Emergency Stop & Full Stock Restore
    // =========================================================================

    suspend fun stopAllAndRestoreStock(context: Context? = null): Boolean = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val sb = StringBuilder()
            val pidPath = StrVault.s(StrVault.TMP_ENGINE_PID)
            val msmPerf = StrVault.s(StrVault.SYS_MSM_PERF)
            val cpuBase = StrVault.s(StrVault.SYS_CPUFREQ)
            val vtsKey = StrVault.s(StrVault.SET_VTS_PARA)
            val touchRateKey = StrVault.s(StrVault.SET_MEMC_TOUCH_RATE)
            val touchProc = StrVault.s(StrVault.PROC_TOUCH_SWITCH)
            // 1. Stop any running ultra_engine.sh daemon cleanly
            sb.appendLine("PID=\$(cat $pidPath 2>/dev/null); [ -n \"\$PID\" ] && kill -TERM \"\$PID\" 2>/dev/null || true")
            // 2. Restore thermal zones, cooling devices, FAS/FLA, core_ctl, and thermal daemons
            appendThermalRestoreCommands(sb)
            // 3. Uncap msm_performance & restore all CPU policies to stock cpuinfo_min..cpuinfo_max + walt
            val msmPerfMod = "/sys/module/msm_performance/parameters/cpu_max_freq"
            sb.appendLine("chmod 0664 $msmPerf $msmPerfMod 2>/dev/null || true")
            sb.appendLine("printf '0:2147483647 1:2147483647 2:2147483647 3:2147483647 4:2147483647 5:2147483647 6:2147483647 7:2147483647' > $msmPerf 2>/dev/null || true")
            sb.appendLine("printf '0:2147483647 1:2147483647 2:2147483647 3:2147483647 4:2147483647 5:2147483647 6:2147483647 7:2147483647' > $msmPerfMod 2>/dev/null || true")
            sb.appendLine("""
                for p in $cpuBase/policy*; do
                  [ -d "${'$'}p" ] || continue
                  chmod 0664 "${'$'}p/scaling_governor" "${'$'}p/scaling_min_freq" "${'$'}p/scaling_max_freq" 2>/dev/null || true
                  imin=${'$'}(cat "${'$'}p/cpuinfo_min_freq" 2>/dev/null)
                  imax=${'$'}(cat "${'$'}p/cpuinfo_max_freq" 2>/dev/null)
                  printf 'walt' > "${'$'}p/scaling_governor" 2>/dev/null || printf 'schedutil' > "${'$'}p/scaling_governor" 2>/dev/null || true
                  [ -n "${'$'}imax" ] && printf '%s' "${'$'}imax" > "${'$'}p/scaling_max_freq" 2>/dev/null || true
                  [ -n "${'$'}imin" ] && printf '%s' "${'$'}imin" > "${'$'}p/scaling_min_freq" 2>/dev/null || true
                done
            """.trimIndent())
            // 4. Restore GPU, CPU cores & cpusets
            appendGpuRestoreCommands(sb)
            appendCoreAndCpusetRestoreCommands(sb)
            sb.appendLine("rm -f $MANUAL_STATE_ENV 2>/dev/null || true")
            // 5. Restore display refresh rate to Auto & saturation to 1.0
            val maxHz = _hwState.value.supportedDisplayModes.maxOfOrNull { it.hz } ?: 0
            sb.appendLine("settings delete system min_refresh_rate 2>/dev/null || true")
            sb.appendLine("settings delete system user_refresh_rate 2>/dev/null || true")
            if (maxHz > 0) {
                sb.appendLine("settings put system peak_refresh_rate ${maxHz}.0 2>/dev/null || true")
            } else {
                sb.appendLine("settings delete system peak_refresh_rate 2>/dev/null || true")
            }
            sb.appendLine("settings put global vivo_screen_refresh_rate_mode 1 2>/dev/null || true")
            sb.appendLine("cmd display set-match-content-frame-rate-pref 1 2>/dev/null || true")
            sb.appendLine("cmd display clear-user-preferred-display-mode 2>/dev/null || true")
            sb.appendLine("service call SurfaceFlinger 1035 i32 -1 >/dev/null 2>&1 || true")
            sb.appendLine("service call SurfaceFlinger 1022 f 1.00 >/dev/null 2>&1 || true")
            // 6. Restore stock touch parameters
            sb.appendLine("settings put system $vtsKey '0,3,3,3' 2>/dev/null || true")
            sb.appendLine("settings put global $touchRateKey 0 2>/dev/null || true")
            sb.appendLine("resetprop -d sys.input.resample.latency 2>/dev/null || setprop sys.input.resample.latency '' 2>/dev/null || true")
            sb.appendLine("resetprop -d debug.vendor.perf.smart_touch 2>/dev/null || setprop debug.vendor.perf.smart_touch '' 2>/dev/null || true")
            sb.appendLine("resetprop -d debug.vendor.perf.smart_touch.move 2>/dev/null || setprop debug.vendor.perf.smart_touch.move '' 2>/dev/null || true")
            sb.appendLine("[ -w $touchProc ] && printf '0' > $touchProc 2>/dev/null || true")

            Shell.cmd(sb.toString()).exec()

            _manualActive.value = false
            _thermalBypassActive.value = false
            _thermalCutoffTripped.value = false
            _activeManualSpec.value = null
            _activeDisplayHzLock.value = 0
            _activeTouchTier.value = "stock"
            _saturation.value = 1.0f

            ActivityLog.add("Restore", "Stopped all tuning & restored 100% stock hardware state")
        }
        if (context != null && _activeRamProfile.value != "stock") {
            applyRamUfsProfile(context, "stock")
        }
        scanHardware(includeDisplayModes = false)
        true
    }

    // =========================================================================
    // FPS Session History Persistence
    // =========================================================================

    fun loadFpsSessions(context: Context) {
        val raw = context.applicationContext.getSharedPreferences(PREF_FPS_SESSIONS, Context.MODE_PRIVATE)
            .getString("sessions", "").orEmpty()
        if (raw.isEmpty()) {
            _fpsSessions.value = emptyList()
            return
        }
        runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<FpsSessionRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list += FpsSessionRecord(
                    id = o.optLong("id"),
                    startedAt = o.optLong("startedAt"),
                    durationSec = o.optInt("durationSec"),
                    avgFps = o.optDouble("avgFps").toFloat(),
                    low1PctFps = o.optDouble("low1PctFps").toFloat(),
                    minFps = o.optInt("minFps"),
                    maxFps = o.optInt("maxFps"),
                    peakCpuC = o.optDouble("peakCpuC").toFloat(),
                    peakBattC = o.optDouble("peakBattC").toFloat(),
                    sampleCount = o.optInt("sampleCount")
                )
            }
            _fpsSessions.value = list
        }
    }

    fun saveFpsSession(context: Context, rec: FpsSessionRecord) {
        val next = (listOf(rec) + _fpsSessions.value).take(25)
        _fpsSessions.value = next
        val arr = JSONArray()
        for (r in next) {
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("startedAt", r.startedAt)
                put("durationSec", r.durationSec)
                put("avgFps", r.avgFps.toDouble())
                put("low1PctFps", r.low1PctFps.toDouble())
                put("minFps", r.minFps)
                put("maxFps", r.maxFps)
                put("peakCpuC", r.peakCpuC.toDouble())
                put("peakBattC", r.peakBattC.toDouble())
                put("sampleCount", r.sampleCount)
            })
        }
        context.applicationContext.getSharedPreferences(PREF_FPS_SESSIONS, Context.MODE_PRIVATE)
            .edit().putString("sessions", arr.toString()).apply()
        ActivityLog.add("FPS", "Saved session: avg ${String.format(Locale.US, "%.1f", rec.avgFps)} FPS, 1% low ${String.format(Locale.US, "%.1f", rec.low1PctFps)} (${rec.durationSec}s)")
    }

    fun clearFpsSessions(context: Context) {
        _fpsSessions.value = emptyList()
        context.applicationContext.getSharedPreferences(PREF_FPS_SESSIONS, Context.MODE_PRIVATE)
            .edit().remove("sessions").apply()
    }

    // =========================================================================
    // Shared Shell Command Builders (Strictly Protecting Battery/PMIC/Modem Zones)
    // =========================================================================

    private fun appendThermalDisableCommands(sb: StringBuilder) {
        sb.appendLine("""
            for svc in $THERMAL_SVC_LIST; do
              st=${'$'}(getprop "init.svc.${'$'}svc" 2>/dev/null)
              [ -n "${'$'}st" ] && stop "${'$'}svc" 2>/dev/null || true
            done
            for c in /sys/devices/system/cpu/cpu*/core_ctl/enable; do
              [ -f "${'$'}c" ] && chmod 0664 "${'$'}c" 2>/dev/null && printf '0' > "${'$'}c" 2>/dev/null || true
            done
            for tz in /sys/class/thermal/thermal_zone*; do
              [ -f "${'$'}tz/mode" ] || continue
              tp=${'$'}(cat "${'$'}tz/type" 2>/dev/null | tr 'A-Z' 'a-z')
              case "${'$'}tp" in
                *batt*|*chg*|*charge*|*vbat*|*ibat*|*usb*|*pmic*|*modem*|*mdmss*|*pa*|*wls*|*qgauge*|*flash*) continue ;;
                *cpu*|*gpu*|*gpuss*|*skin*|*shell*|*board*|*quiet*|*xo*|*ddr*|*soc*|*tsens*)
                  chmod 0664 "${'$'}tz/mode" 2>/dev/null || true
                  printf 'disabled' > "${'$'}tz/mode" 2>/dev/null || true ;;
              esac
            done
            for cd in /sys/class/thermal/cooling_device*; do
              [ -f "${'$'}cd/cur_state" ] || continue
              ct=${'$'}(cat "${'$'}cd/type" 2>/dev/null | tr 'A-Z' 'a-z')
              case "${'$'}ct" in
                *batt*|*chg*|*charge*|*pmic*|*usb*|*modem*|*pa*|*lcd*|*panel*|*backlight*|*camera*) continue ;;
                *gpu*|*kgsl*|*cpu*|*cpufreq*|*cluster*|*ddr*|*display-fps*|*pause*)
                  chmod 0664 "${'$'}cd/cur_state" 2>/dev/null || true
                  printf '0' > "${'$'}cd/cur_state" 2>/dev/null || true ;;
              esac
            done
            for f in /sys/rsc/fas/enable /sys/rsc/fas/fla_enable /sys/rsc/fas/fas_mem/enable /sys/rsc/fas/fas_gc_freq_limit /sys/rsc/fas/fas_gc_uclamp /sys/rsc/cpucap_notif /sys/class/tshell/shelltemp_en /sys/class/tshell/amb_enable; do
              [ -e "${'$'}f" ] && chmod 0664 "${'$'}f" 2>/dev/null && printf '0' > "${'$'}f" 2>/dev/null || true
            done
            [ -e /proc/pem/thml_type ] && chmod 0664 /proc/pem/thml_type 2>/dev/null && printf '17' > /proc/pem/thml_type 2>/dev/null || true
            [ -e /dev/cpuctl/heatlimit/cpu.cfs_quota_us ] && chmod 0664 /dev/cpuctl/heatlimit/cpu.cfs_quota_us 2>/dev/null && printf -- '-1' > /dev/cpuctl/heatlimit/cpu.cfs_quota_us 2>/dev/null || true
            [ -e /dev/cpuset/heatlimit/cpus ] && chmod 0664 /dev/cpuset/heatlimit/cpus 2>/dev/null && printf '0-7' > /dev/cpuset/heatlimit/cpus 2>/dev/null || true
            [ -e /proc/uclamp/reset ] && printf '1' > /proc/uclamp/reset 2>/dev/null || true
            settings put system vivo_gamethermal_switch 0 2>/dev/null || true
        """.trimIndent())
    }

    private fun appendThermalRestoreCommands(sb: StringBuilder) {
        sb.appendLine("""
            for cd in /sys/class/thermal/cooling_device*; do
              [ -f "${'$'}cd/cur_state" ] || continue
              chmod 0664 "${'$'}cd/cur_state" 2>/dev/null || true
              printf '0' > "${'$'}cd/cur_state" 2>/dev/null || true
            done
            for tz in /sys/class/thermal/thermal_zone*; do
              [ -f "${'$'}tz/mode" ] || continue
              chmod 0664 "${'$'}tz/mode" 2>/dev/null || true
              printf 'enabled' > "${'$'}tz/mode" 2>/dev/null || true
            done
            for c in /sys/devices/system/cpu/cpu*/core_ctl/enable; do
              [ -f "${'$'}c" ] && chmod 0664 "${'$'}c" 2>/dev/null && printf '1' > "${'$'}c" 2>/dev/null || true
            done
            [ -e /sys/rsc/fas/fla_enable ] && chmod 0664 /sys/rsc/fas/fla_enable 2>/dev/null && printf '1' > /sys/rsc/fas/fla_enable 2>/dev/null || true
            [ -e /sys/rsc/fas/fas_mem/enable ] && chmod 0664 /sys/rsc/fas/fas_mem/enable 2>/dev/null && printf '1' > /sys/rsc/fas/fas_mem/enable 2>/dev/null || true
            [ -e /sys/rsc/fas/fas_gc_freq_limit ] && chmod 0664 /sys/rsc/fas/fas_gc_freq_limit 2>/dev/null && printf '1' > /sys/rsc/fas/fas_gc_freq_limit 2>/dev/null || true
            [ -e /sys/rsc/fas/fas_gc_uclamp ] && chmod 0664 /sys/rsc/fas/fas_gc_uclamp 2>/dev/null && printf '1' > /sys/rsc/fas/fas_gc_uclamp 2>/dev/null || true
            [ -e /sys/rsc/cpucap_notif ] && chmod 0664 /sys/rsc/cpucap_notif 2>/dev/null && printf '1' > /sys/rsc/cpucap_notif 2>/dev/null || true
            [ -e /proc/pem/thml_type ] && chmod 0664 /proc/pem/thml_type 2>/dev/null && printf '0' > /proc/pem/thml_type 2>/dev/null || true
            [ -e /dev/cpuctl/heatlimit/cpu.cfs_quota_us ] && chmod 0664 /dev/cpuctl/heatlimit/cpu.cfs_quota_us 2>/dev/null && printf -- '-1' > /dev/cpuctl/heatlimit/cpu.cfs_quota_us 2>/dev/null || true
            [ -e /dev/cpuset/heatlimit/cpus ] && chmod 0664 /dev/cpuset/heatlimit/cpus 2>/dev/null && printf '0-7' > /dev/cpuset/heatlimit/cpus 2>/dev/null || true
            [ -e /sys/class/tshell/shelltemp_en ] && chmod 0664 /sys/class/tshell/shelltemp_en 2>/dev/null && printf '1' > /sys/class/tshell/shelltemp_en 2>/dev/null || true
            [ -e /sys/class/tshell/amb_enable ] && chmod 0664 /sys/class/tshell/amb_enable 2>/dev/null && printf '1' > /sys/class/tshell/amb_enable 2>/dev/null || true
            for svc in $THERMAL_SVC_LIST $VIVO_PERF_KEEPALIVE_SVCS; do
              st=${'$'}(getprop "init.svc.${'$'}svc" 2>/dev/null)
              [ "${'$'}st" = "stopped" ] && start "${'$'}svc" 2>/dev/null || true
            done
            settings put system vivo_gamethermal_switch 1 2>/dev/null || true
        """.trimIndent())
    }

    private fun appendGpuRestoreCommands(sb: StringBuilder) {
        sb.appendLine("""
            if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
              K=/sys/class/kgsl/kgsl-3d0
              chmod 0664 "${'$'}K/thermal_pwrlevel" "${'$'}K/throttling" "${'$'}K/min_pwrlevel" "${'$'}K/max_pwrlevel" "${'$'}K/default_pwrlevel" "${'$'}K/max_gpuclk" "${'$'}K/devfreq/governor" "${'$'}K/devfreq/min_freq" "${'$'}K/devfreq/max_freq" 2>/dev/null || true
              printf '0' > "${'$'}K/force_clk_on" 2>/dev/null || true
              printf '0' > "${'$'}K/force_bus_on" 2>/dev/null || true
              printf '0' > "${'$'}K/force_rail_on" 2>/dev/null || true
              printf '0' > "${'$'}K/force_no_nap" 2>/dev/null || true
              printf '1' > "${'$'}K/bus_split" 2>/dev/null || true
              printf '1' > "${'$'}K/throttling" 2>/dev/null || true
              nlvl=${'$'}(cat "${'$'}K/num_pwrlevels" 2>/dev/null)
              [ -n "${'$'}nlvl" ] && low=${'$'}((nlvl - 1)) || low=11
              printf '%s' "${'$'}low" > "${'$'}K/min_pwrlevel" 2>/dev/null || true
              printf '0' > "${'$'}K/max_pwrlevel" 2>/dev/null || true
              printf '%s' "${'$'}low" > "${'$'}K/default_pwrlevel" 2>/dev/null || true
              printf '0' > "${'$'}K/thermal_pwrlevel" 2>/dev/null || true
              printf '0' > "${'$'}K/devfreq/adrenoboost" 2>/dev/null || true
              printf 'msm-adreno-tz' > "${'$'}K/devfreq/governor" 2>/dev/null || true
              gmax=${'$'}(cat "${'$'}K/gpu_available_frequencies" 2>/dev/null | tr ' ' '\n' | sort -nr | head -n 1)
              gmin=${'$'}(cat "${'$'}K/gpu_available_frequencies" 2>/dev/null | tr ' ' '\n' | sort -n | grep -E '^[0-9]+' | head -n 1)
              [ -n "${'$'}gmax" ] && printf '%s' "${'$'}gmax" > "${'$'}K/max_gpuclk" 2>/dev/null || true
              [ -n "${'$'}gmin" ] && printf '%s' "${'$'}gmin" > "${'$'}K/devfreq/min_freq" 2>/dev/null || true
              [ -n "${'$'}gmax" ] && printf '%s' "${'$'}gmax" > "${'$'}K/devfreq/max_freq" 2>/dev/null || true
            else
              printf -- '-1' > /proc/gpufreqv2/fix_target_opp_index 2>/dev/null || true
              printf '0' > /proc/gpufreq/gpufreq_opp_freq 2>/dev/null || true
              printf '0' > /sys/module/ged/parameters/ged_boost_enable 2>/dev/null || true
              printf '0' > /sys/module/ged/parameters/gpu_boost_enable 2>/dev/null || true
              printf '0' > /sys/module/ged/parameters/gx_boost_on 2>/dev/null || true
              for md in /sys/class/devfreq/*mali* /sys/class/devfreq/*gpu* /sys/class/devfreq/*gpufreq*; do
                case "${'$'}{md##*/}" in *gpubw*) continue ;; esac
                if [ -d "${'$'}md" ] && [ -f "${'$'}md/available_frequencies" ]; then
                  chmod 0664 "${'$'}md/governor" "${'$'}md/min_freq" "${'$'}md/max_freq" 2>/dev/null || true
                  printf 'simple_ondemand' > "${'$'}md/governor" 2>/dev/null || true
                  gmax=${'$'}(cat "${'$'}md/available_frequencies" 2>/dev/null | tr ' ' '\n' | sort -nr | head -n 1)
                  gmin=${'$'}(cat "${'$'}md/available_frequencies" 2>/dev/null | tr ' ' '\n' | sort -n | grep -E '^[0-9]+' | head -n 1)
                  [ -n "${'$'}gmin" ] && printf '%s' "${'$'}gmin" > "${'$'}md/min_freq" 2>/dev/null || true
                  [ -n "${'$'}gmax" ] && printf '%s' "${'$'}gmax" > "${'$'}md/max_freq" 2>/dev/null || true
                  break
                fi
              done
            fi
        """.trimIndent())
    }

    private fun appendCoreAndCpusetRestoreCommands(sb: StringBuilder, includeCores: Boolean = true) {
        if (includeCores) {
            sb.appendLine("""
                for i in 1 2 3 4 5 6 7; do
                  [ -f "/sys/devices/system/cpu/cpu${'$'}i/online" ] && printf '1' > "/sys/devices/system/cpu/cpu${'$'}i/online" 2>/dev/null || true
                done
            """.trimIndent())
        }
        sb.appendLine("""
            printf '0-7' > /dev/cpuset/top-app/cpus 2>/dev/null || true
            printf '0-7' > /dev/cpuset/foreground/cpus 2>/dev/null || true
            printf '0-3' > /dev/cpuset/background/cpus 2>/dev/null || true
            printf '0-3' > /dev/cpuset/system-background/cpus 2>/dev/null || true
        """.trimIndent())
    }
}
