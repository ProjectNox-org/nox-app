package eu.kanade.translation.recognizer

import android.content.Context
import eu.kanade.translation.detection.AotInpaintService
import eu.kanade.translation.detection.DbnetModelAsset
import eu.kanade.translation.detection.DbnetModelStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

enum class ModelPackState {
    BUNDLED,
    NOT_INSTALLED,
    DOWNLOADING,
    PAUSED,
    INSTALLED,
    ERROR,
}

data class OcrModelPackInfo(
    val id: String,
    val title: String,
    val subtitle: String,
    val directoryLabel: String,
    val totalBytes: Long,
    val installedBytes: Long,
    val state: ModelPackState,
    val sha256Label: String,
    val compatibleWithDevice: Boolean,
    val errorMessage: String? = null,
)

/**
 * Manages built-in bundled OCR assets as well as optional downloadable local detection,
 * specialist recognition, and inpainting packs with SHA-256 verification and atomic writes.
 */
class OcrModelManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = mutableMapOf<String, Job>()

    private data class PackSpec(
        val id: String,
        val title: String,
        val subtitle: String,
        val relativeDir: String,
        val assets: List<DbnetModelAsset>,
        val bundled: Boolean,
        val requiresArm64: Boolean,
    )

    private val specs = listOf(
        PackSpec(
            id = PACK_PPOCR_BUNDLED,
            title = "PaddleOCR PP-OCRv6 (Embutido)",
            subtitle = "Detector + Reconhecimento ONNX (EN/PT/ES/JA/ZH) incluído no APK • Apache-2.0",
            relativeDir = "assets/models",
            assets = emptyList(),
            bundled = true,
            requiresArm64 = false,
        ),
        PackSpec(
            id = PACK_PPOCR_KO_V5,
            title = "PaddleOCR Coreano PP-OCRv5 Mobile",
            subtitle = "Reconhecedor Hangul/EN dedicado para Manhwas e Webtoons (~13,4 MB, Apache-2.0, ARM64 + x86_64)",
            relativeDir = "models/paddle/korean",
            assets = KOREAN_PPOCRV5_ASSETS,
            bundled = false,
            requiresArm64 = false,
        ),
        PackSpec(
            id = PACK_MANGA_OCR_JP,
            title = "Manga-OCR Mobile (Especialista Japonês)",
            subtitle = "Resgate offline para japonês vertical, furigana e fontes estilizadas (~64,7 MB, Apache-2.0)",
            relativeDir = MANGA_OCR_RELATIVE_DIR,
            assets = MANGA_OCR_MOBILE_ASSETS,
            bundled = false,
            requiresArm64 = false,
        ),
        PackSpec(
            id = PACK_DBNET_V3,
            title = "DBNet Native v3 (ARM64)",
            subtitle = "Detector NCNN nativo para layouts angulados (~153 MB, SHA-256 verificado)",
            relativeDir = "models/dbnet-v3",
            assets = DbnetModelStore.ASSETS,
            bundled = false,
            requiresArm64 = true,
        ),
        PackSpec(
            id = PACK_AOT_INPAINT,
            title = "AOT-GAN Neural Inpainter (ARM64)",
            subtitle = "Reconstrução neural de fundo atrás de SFX/gradientes (~11,4 MB, SHA-256 verificado)",
            relativeDir = AotInpaintService.MODEL_RELATIVE_DIR,
            assets = DbnetModelStore.INPAINTER_ASSETS,
            bundled = false,
            requiresArm64 = true,
        ),
    )

    private val _packs = MutableStateFlow<List<OcrModelPackInfo>>(emptyList())
    val packs: StateFlow<List<OcrModelPackInfo>> = _packs.asStateFlow()

    init {
        refreshStatus()
    }

    fun refreshStatus() {
        val arm64 = SmartOcrEngine.isArm64Device()
        _packs.value = specs.map { spec ->
            if (spec.bundled) {
                val assetBytes = runCatching {
                    listOf(
                        "models/det/inference.onnx",
                        "models/rec/inference.onnx",
                        "models/rec/inference.yml",
                    ).sumOf { path ->
                        appContext.assets.openFd(path).use { it.length }
                    }
                }.getOrDefault(31_190_469L)
                OcrModelPackInfo(
                    id = spec.id,
                    title = spec.title,
                    subtitle = spec.subtitle,
                    directoryLabel = spec.relativeDir,
                    totalBytes = assetBytes,
                    installedBytes = assetBytes,
                    state = ModelPackState.BUNDLED,
                    sha256Label = "Embutido e assinado no APK",
                    compatibleWithDevice = true,
                )
            } else {
                val dir = File(appContext.filesDir, spec.relativeDir)
                val expectedTotal = spec.assets.sumOf { it.size }
                val installedBytes = spec.assets.sumOf { asset ->
                    val f = File(dir, asset.name)
                    if (f.isFile && f.length() == asset.size) f.length() else 0L
                }
                val partBytes = spec.assets.sumOf { asset ->
                    dir.listFiles()?.firstOrNull { it.name.startsWith(asset.name) && it.name.endsWith(".part") }?.length() ?: 0L
                }
                val isDownloading = activeJobs[spec.id]?.isActive == true
                val allPresent = installedBytes == expectedTotal && expectedTotal > 0L
                val state = when {
                    isDownloading -> ModelPackState.DOWNLOADING
                    allPresent -> ModelPackState.INSTALLED
                    partBytes > 0L -> ModelPackState.PAUSED
                    else -> ModelPackState.NOT_INSTALLED
                }
                OcrModelPackInfo(
                    id = spec.id,
                    title = spec.title,
                    subtitle = spec.subtitle,
                    directoryLabel = dir.absolutePath,
                    totalBytes = expectedTotal,
                    installedBytes = if (allPresent) installedBytes else (installedBytes + partBytes),
                    state = state,
                    sha256Label = spec.assets.firstOrNull()?.sha256?.take(12)?.plus("...") ?: "SHA-256",
                    compatibleWithDevice = !spec.requiresArm64 || arm64,
                )
            }
        }
    }

    fun downloadPack(packId: String) {
        val spec = specs.firstOrNull { it.id == packId && !it.bundled } ?: return
        if (activeJobs[packId]?.isActive == true) return
        val dir = File(appContext.filesDir, spec.relativeDir).apply { mkdirs() }
        activeJobs[packId] = scope.launch {
            updatePackState(packId, ModelPackState.DOWNLOADING, error = null)
            try {
                for (asset in spec.assets) {
                    coroutineContext.ensureActive()
                    val target = File(dir, asset.name)
                    if (target.isFile && target.length() == asset.size && sha256Of(target) == asset.sha256) {
                        continue
                    }
                    val partFile = File(dir, "${asset.name}.part")
                    downloadAndVerifyAsset(asset, partFile, target) {
                        coroutineContext.ensureActive()
                    }
                }
                activeJobs.remove(packId)
                refreshStatus()
            } catch (_: CancellationException) {
                activeJobs.remove(packId)
                refreshStatus()
            } catch (err: Throwable) {
                activeJobs.remove(packId)
                updatePackState(
                    packId,
                    ModelPackState.ERROR,
                    error = err.message ?: "Erro ao baixar modelo",
                )
            }
        }
    }

    fun pauseOrCancel(packId: String) {
        activeJobs.remove(packId)?.cancel()
        refreshStatus()
    }

    fun removePack(packId: String) {
        activeJobs.remove(packId)?.cancel()
        val spec = specs.firstOrNull { it.id == packId && !it.bundled } ?: return
        val dir = File(appContext.filesDir, spec.relativeDir)
        if (dir.exists()) {
            dir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
        refreshStatus()
    }

    fun totalOptionalStorageBytes(): Long = _packs.value
        .filter { it.id != PACK_PPOCR_BUNDLED }
        .sumOf { it.installedBytes }

    private fun downloadAndVerifyAsset(
        asset: DbnetModelAsset,
        partFile: File,
        target: File,
        checkCancelled: () -> Unit,
    ) {
        val conn = (URL(asset.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            conn.inputStream.use { input ->
                partFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        checkCancelled()
                        val read = input.read(buf)
                        if (read < 0) break
                        if (read == 0) continue
                        written += read
                        if (written > asset.size) error("Arquivo maior que o tamanho esperado")
                        digest.update(buf, 0, read)
                        out.write(buf, 0, read)
                    }
                    out.fd.sync()
                }
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (written != asset.size || actualHash != asset.sha256) {
                partFile.delete()
                error("Falha SHA-256 em ${asset.name}")
            }
            Files.move(
                partFile.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
            refreshStatus()
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                if (read > 0) digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun updatePackState(packId: String, state: ModelPackState, error: String?) {
        _packs.value = _packs.value.map {
            if (it.id == packId) it.copy(state = state, errorMessage = error) else it
        }
    }

    companion object {
        const val PACK_PPOCR_BUNDLED = "ppocr_v6_bundled"
        const val PACK_PPOCR_KO_V5 = "ppocr_korean_v5"
        const val PACK_MANGA_OCR_JP = "manga_ocr_mobile_jp"
        const val PACK_DBNET_V3 = "dbnet_v3_native"
        const val PACK_AOT_INPAINT = "aot_gan_inpainter"

        const val MANGA_OCR_RELATIVE_DIR = "models/manga-ocr-mobile"

        val KOREAN_PPOCRV5_ASSETS = listOf(
            DbnetModelAsset(
                name = "inference.onnx",
                url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/korean/rec.onnx",
                size = 13_401_252L,
                sha256 = "322f140154c820fcb83c3d24cfe42c9ec70dd1a1834163306a7338136e4f1eaa",
            ),
            DbnetModelAsset(
                name = "dict.txt",
                url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/korean/dict.txt",
                size = 47_451L,
                sha256 = "a88071c68c01707489baa79ebe0405b7beb5cca229f4fc94cc3ef992328802d7",
            ),
        )

        val MANGA_OCR_MOBILE_ASSETS = listOf(
            DbnetModelAsset(
                name = "encoder.onnx",
                url = "https://huggingface.co/ogkalu/manga-ocr-mobile/resolve/main/encoder.onnx",
                size = 17_070_003L,
                sha256 = "d1fb455a07c1508cc56a4f4e15e2ed74aca9a4d78fd220ecc0ff39625d67e1b3",
            ),
            DbnetModelAsset(
                name = "decoder_init.onnx",
                url = "https://huggingface.co/ogkalu/manga-ocr-mobile/resolve/main/decoder_init.onnx",
                size = 24_875_052L,
                sha256 = "612f97e22848620fb36fcac611467689cb4213d91f2d84f6a19042ad57d475f1",
            ),
            DbnetModelAsset(
                name = "decoder_step.onnx",
                url = "https://huggingface.co/ogkalu/manga-ocr-mobile/resolve/main/decoder_step.onnx",
                size = 22_776_797L,
                sha256 = "a244b814a3a669190f9eae737960997633597cfa055fa186347e872bee834bc9",
            ),
            DbnetModelAsset(
                name = "vocab.txt",
                url = "https://huggingface.co/ogkalu/manga-ocr-mobile/resolve/main/vocab.txt",
                size = 37_193L,
                sha256 = "879d9a69df070dbdf143f64bb3daf73d367741980f18a2f6d08a12e68a598a11",
            ),
        )

        fun isKoreanPaddlePackInstalled(context: Context): Boolean {
            val dir = File(context.applicationContext.filesDir, "models/paddle/korean")
            return KOREAN_PPOCRV5_ASSETS.all { asset ->
                val f = File(dir, asset.name)
                f.isFile && f.length() == asset.size
            }
        }

        fun isMangaOcrPackInstalled(context: Context): Boolean {
            val dir = File(context.applicationContext.filesDir, MANGA_OCR_RELATIVE_DIR)
            return MANGA_OCR_MOBILE_ASSETS.all { asset ->
                val f = File(dir, asset.name)
                f.isFile && f.length() == asset.size
            }
        }
    }
}
