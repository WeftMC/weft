package weft.world;

import com.velocitypowered.natives.compression.VelocityCompressor;
import com.velocitypowered.natives.util.Natives;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.DataFormatException;
import weft.Switch;

/**
 * Packs chunks for the region files with libdeflate, which the server has on board for its network packets, instead of Java's zlib. The result is the same format, which every
 * program reads, and unpacks to the same bytes; at the same level it is about as small and takes less than half of the time. Where the library does not exist (Windows),
 * Java's zlib and its level stay.
 */
public final class SavePack {

    static final Switch SWITCH = Switch.of("savepack", true);
    private static final boolean NATIVE = SWITCH.enabled() && Natives.compress.getLoadedVariant().startsWith("libdeflate");
    private static final int LEVEL = level();
    private static final int KEEP = 4 << 20;
    private static final ThreadLocal<SavePack> MINE = ThreadLocal.withInitial(SavePack::new);

    private final VelocityCompressor compressor = Natives.compress.get().create(LEVEL); // lives as long as the worker threads, which is as long as the server
    private byte[] raw = new byte[1 << 18];
    private ByteBuf in = Unpooled.directBuffer(1 << 18);
    private ByteBuf out = Unpooled.directBuffer(1 << 16);
    private boolean used;

    private SavePack() {
    }

    /**
     * The packing level: -Dweft.savepack.level, else compression-level of paper-global.yml (which Paper itself only uses for the network), else 1. Paper's files have
     * level 6; level 1 makes them about a tenth larger and is much faster. What is in them is the same.
     */
    private static int level() {
        final io.papermc.paper.configuration.GlobalConfiguration paper = io.papermc.paper.configuration.GlobalConfiguration.get(); // null in tests
        final int level = Integer.getInteger("weft.savepack.level", paper == null ? 1 : paper.misc.compressionLevel.or(1));
        return level < 1 || level > 12 ? 6 : level; // -1 is the usual level; 0 would not pack at all
    }

    /** A stream that packs everything at once when it is closed, or null if this is not possible. */
    public static OutputStream open(final OutputStream target) {
        if (!NATIVE || !SWITCH.on()) {
            return null;
        }
        final SavePack mine = MINE.get();
        if (mine.used) {
            return null;
        }
        mine.used = true;
        return mine.new Collector(target);
    }

    private final class Collector extends OutputStream {

        private final OutputStream target;
        private int size;
        private boolean closed;

        private Collector(final OutputStream target) {
            this.target = target;
        }

        private void grow(final int needed) {
            SavePack.this.raw = java.util.Arrays.copyOf(SavePack.this.raw, Math.max(needed, SavePack.this.raw.length * 2));
        }

        @Override
        public void write(final int value) {
            if (this.size == SavePack.this.raw.length) {
                this.grow(this.size + 1);
            }
            SavePack.this.raw[this.size++] = (byte) value;
        }

        @Override
        public void write(final byte[] from, final int offset, final int length) {
            if (this.size + length > SavePack.this.raw.length) {
                this.grow(Math.addExact(this.size, length));
            }
            System.arraycopy(from, offset, SavePack.this.raw, this.size, length);
            this.size += length;
        }

        @Override
        public void close() throws IOException {
            if (this.closed) {
                return;
            }
            this.closed = true;
            final SavePack pack = SavePack.this;
            try {
                pack.in.clear().writeBytes(pack.raw, 0, this.size);
                pack.out.clear();
                pack.compressor.deflate(pack.in, pack.out);
                pack.out.readBytes(this.target, pack.out.readableBytes());
            } catch (final DataFormatException ex) {
                throw new IOException(ex);
            } finally {
                if (pack.raw.length > KEEP) {
                    pack.raw = new byte[1 << 18];
                    pack.in.release();
                    pack.in = Unpooled.directBuffer(1 << 18);
                    pack.out.release();
                    pack.out = Unpooled.directBuffer(1 << 16);
                }
                pack.used = false;
                this.target.close();
            }
        }
    }
}
