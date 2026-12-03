package mihon.core.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveException
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.concurrent.Volatile

/**
 * Reads an archive from a file descriptor.
 *
 * Small archives are memory-mapped; larger ones are streamed through libarchive's file
 * descriptor reader so the process never maps an unbounded amount of address space.
 */
class ArchiveReader(pfd: ParcelFileDescriptor) : Closeable {
    private val size = pfd.statSize
    private val mmapAddress: Long
    private val streamPfd: ParcelFileDescriptor?

    init {
        if (size <= 0L) {
            throw IOException("Cannot read archive: file is empty (size=$size)")
        }
        if (size <= MAX_MMAP_BYTES) {
            mmapAddress = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)
            streamPfd = null
        } else {
            mmapAddress = 0L
            // Callers usually close the descriptor right after construction, so keep our own copy.
            streamPfd = pfd.dup()
        }
    }

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T {
        if (mmapAddress == 0L) {
            return FileDescriptorArchiveStream(dupStreamPfd()).use {
                block(generateSequence { it.getNextEntry() })
            }
        }
        return ArchiveInputStream(mmapAddress, size).use {
            block(generateSequence { it.getNextEntry() })
        }
    }

    fun getInputStream(entryName: String): InputStream? {
        if (mmapAddress == 0L) {
            val archive = FileDescriptorArchiveStream(dupStreamPfd())
            try {
                while (true) {
                    val entry = archive.getNextEntry() ?: break
                    if (entry.name == entryName) {
                        return archive
                    }
                }
            } catch (e: ArchiveException) {
                archive.close()
                throw e
            }
            archive.close()
            return null
        }

        val archive = ArchiveInputStream(mmapAddress, size)
        try {
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.name == entryName) {
                    return archive
                }
            }
        } catch (e: ArchiveException) {
            archive.close()
            throw e
        }
        archive.close()
        return null
    }

    private fun dupStreamPfd(): ParcelFileDescriptor {
        val source = streamPfd ?: throw IOException("Archive stream descriptor is unavailable")
        return source.dup()
    }

    override fun close() {
        if (mmapAddress != 0L) {
            Os.munmap(mmapAddress, size)
        } else {
            streamPfd?.close()
        }
    }

    companion object {
        private const val MAX_MMAP_BYTES = 256L * 1024L * 1024L
    }
}

/**
 * [InputStream] over a libarchive reader opened on a file descriptor.
 *
 * Mirrors [ArchiveInputStream] but avoids mapping the whole archive into memory.
 * Takes ownership of [pfd].
 */
private class FileDescriptorArchiveStream(private val pfd: ParcelFileDescriptor) : InputStream() {
    private val lock = Any()

    @Volatile
    private var isClosed = false

    private val archive = Archive.readNew()

    init {
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            Archive.readOpenFd(archive, pfd.fd, 0L)
        } catch (e: ArchiveException) {
            close()
            throw e
        }
    }

    private val oneByteBuffer = ByteBuffer.allocateDirect(1)

    fun getNextEntry(): ArchiveEntry? {
        return Archive.readNextHeader(archive).takeUnless { it == 0L }?.let { entry ->
            val name = me.zhanghai.android.libarchive.ArchiveEntry.pathnameUtf8(entry)
                ?: me.zhanghai.android.libarchive.ArchiveEntry.pathname(entry)?.decodeToString()
                ?: return null
            val isFile = me.zhanghai.android.libarchive.ArchiveEntry.filetype(entry) ==
                me.zhanghai.android.libarchive.ArchiveEntry.AE_IFREG
            ArchiveEntry(name, isFile)
        }
    }

    override fun read(): Int {
        synchronized(lock) {
            if (isClosed) return -1
            read(oneByteBuffer)
            return if (oneByteBuffer.hasRemaining()) oneByteBuffer.get().toUByte().toInt() else -1
        }
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (off < 0 || len < 0 || len > b.size - off) {
            throw IndexOutOfBoundsException()
        }
        if (len == 0) return 0
        synchronized(lock) {
            if (isClosed) return -1
            if (off == 0 && len == b.size) {
                val buffer = ByteBuffer.wrap(b)
                read(buffer)
                return if (buffer.hasRemaining()) buffer.remaining() else -1
            }
            val scratch = ByteArray(len)
            val buffer = ByteBuffer.wrap(scratch)
            read(buffer)
            val bytesRead = buffer.remaining()
            if (bytesRead <= 0) return -1
            scratch.copyInto(
                destination = b,
                destinationOffset = off,
                startIndex = 0,
                endIndex = bytesRead,
            )
            return bytesRead
        }
    }

    private fun read(buffer: ByteBuffer) {
        buffer.clear()
        Archive.readData(archive, buffer)
        buffer.flip()
    }

    override fun close() {
        synchronized(lock) {
            if (isClosed) return
            isClosed = true
            Archive.readFree(archive)
            pfd.close()
        }
    }
}
