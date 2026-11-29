package eu.kanade.translation.detection

import android.util.Log

/**
 * Accessed only by DbnetService in :dbnet; never initialize this in the reader process.
 *
 * The optional NCNN payload (libyomotsu_dbnet) is not shipped in Nox, so the load is attempted
 * once and a failure is reported as "unavailable" instead of throwing from the initializer.
 */
internal object DbnetNativeBackend : DbnetBackend {
    private const val TAG = "DbnetNativeBackend"

    private val available: Boolean by lazy {
        runCatching { System.loadLibrary("yomotsu_dbnet") }
            .onFailure { error ->
                Log.w(TAG, "libyomotsu_dbnet.so is not bundled in Nox; DBNet/AOT is unavailable, falling back", error)
            }
            .isSuccess
    }

    private external fun createNative(param: String, bin: String): Long
    private external fun releaseNative(handle: Long)
    private external fun inferNative(
        handle: Long,
        input: FloatArray,
        width: Int,
        height: Int,
        db: FloatArray,
        mask: FloatArray,
        dimensions: IntArray,
    ): Int
    private external fun inpaintAotNative(
        handle: Long,
        img: FloatArray,
        mask: FloatArray,
        s: Int,
        outArr: FloatArray,
    ): Int

    override fun create(param: String, bin: String) = if (available) createNative(param, bin) else 0L
    override fun release(handle: Long) {
        if (available) releaseNative(handle)
    }
    override fun infer(
        handle: Long,
        input: FloatArray,
        width: Int,
        height: Int,
        db: FloatArray,
        mask: FloatArray,
        dimensions: IntArray,
    ) = if (available) inferNative(handle, input, width, height, db, mask, dimensions) else -1

    override fun inpaintAot(
        handle: Long,
        img: FloatArray,
        mask: FloatArray,
        s: Int,
        out: FloatArray,
    ) = if (available) inpaintAotNative(handle, img, mask, s, out) else -1
}
