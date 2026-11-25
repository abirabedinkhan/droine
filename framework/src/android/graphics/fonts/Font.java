package android.graphics.fonts;

import android.content.res.AssetManager;
import android.content.res.Resources;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** A font file. Its weight and slant are used; text is drawn with the system's font. */
public final class Font {
    private final ByteBuffer data;
    private final FontStyle style;
    private Font(ByteBuffer d, FontStyle s) { data = d; style = s; }
    public FontStyle getStyle() { return style; }
    public ByteBuffer getBuffer() { return data.asReadOnlyBuffer(); }
    public File getFile() { return null; }
    public int getTtcIndex() { return 0; }
    public FontVariationAxis[] getAxes() { return null; }
    public android.os.LocaleList getLocaleList() { return android.os.LocaleList.getEmptyLocaleList(); }

    public static final class Builder {
        private ByteBuffer data;
        private IOException failed;
        private int weight = -1, slant = -1;
        public Builder(ByteBuffer b) { data = b; }
        public Builder(File f) { this(f, null); }
        private Builder(File f, Object none) { try (InputStream i = new FileInputStream(f)) { data = ByteBuffer.wrap(i.readAllBytes()); } catch (IOException e) { failed = e; } }
        public Builder(ParcelFileDescriptor p) { this(p, 0, -1); }
        public Builder(ParcelFileDescriptor p, long at, long n) {
            try (InputStream i = new FileInputStream(p.getFileDescriptor())) {
                i.skipNBytes(at);
                data = ByteBuffer.wrap(n < 0 ? i.readAllBytes() : i.readNBytes((int) n));
            } catch (IOException e) { failed = e; }
        }
        public Builder(AssetManager a, String path) { try (InputStream i = a.open(path)) { data = ByteBuffer.wrap(i.readAllBytes()); } catch (IOException e) { failed = e; } }
        public Builder(Resources r, int id) {
            try (InputStream i = r.openRawResource(id)) { data = ByteBuffer.wrap(i.readAllBytes()); }
            catch (IOException e) { failed = e; }
            catch (RuntimeException e) { failed = new java.io.FileNotFoundException("font resource " + id); }
        }
        public Builder setWeight(int w) { weight = w; return this; }
        public Builder setSlant(int s) { slant = s; return this; }
        public Builder setTtcIndex(int i) { return this; }
        public Builder setFontVariationSettings(String s) { return this; }
        public Builder setFontVariationSettings(FontVariationAxis[] a) { return this; }
        public Font build() throws IOException {
            if (failed != null) throw failed;
            int w = 400, s = 0;
            try {
                ByteBuffer b = data.duplicate();
                int tag = b.getInt(0);
                if (tag != 0x00010000 && tag != 0x4f54544f && tag != 0x74727565 && tag != 0x74746366) throw new IOException("Failed to read font contents");
                int at = tag == 0x74746366 ? b.getInt(12) : 0;
                for (int i = 0, n = b.getShort(at + 4) & 0xffff; i < n; i++) {
                    int e = at + 12 + 16 * i;
                    if (b.getInt(e) == 0x4f532f32) { // OS/2
                        int o = b.getInt(e + 8);
                        w = b.getShort(o + 4) & 0xffff;
                        s = b.getShort(o + 62) & 1;
                    }
                }
            } catch (IndexOutOfBoundsException e) { throw new IOException("Failed to read font contents"); }
            return new Font(data, new FontStyle(Math.max(1, Math.min(1000, weight > 0 ? weight : w)), slant >= 0 ? slant : s));
        }
    }
}
