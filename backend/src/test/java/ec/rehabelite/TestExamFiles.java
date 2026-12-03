package ec.rehabelite;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

/**
 * Synthetic exam files for the tests (MEJ-11), generated in memory: images and PDFs that carry recognizable metadata
 * ({@link #SECRET}) so the tests can check it is removed. No real image or document is ever used.
 */
public final class TestExamFiles {

    /** Text put in every kind of metadata; it must never reach the stored file. */
    public static final String SECRET = "SyntheticSecretMetadata";

    private TestExamFiles() {
    }

    /** A JPEG with an EXIF segment (orientation and a description), an XMP segment and a comment. */
    public static byte[] jpegWithMetadata(int width, int height, int orientation) {
        byte[] plain = image(width, height, "jpg");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, 2); // SOI
        segment(out, 0xE1, exif(orientation));
        segment(out, 0xE1, ("http://ns.adobe.com/xap/1.0/\0<x:xmpmeta>" + SECRET + "</x:xmpmeta>")
                .getBytes(StandardCharsets.US_ASCII));
        segment(out, 0xFE, (SECRET + " comment").getBytes(StandardCharsets.US_ASCII));
        out.write(plain, 2, plain.length - 2);
        return out.toByteArray();
    }

    /** A PNG with tEXt, iTXt and tIME chunks before the image data. */
    public static byte[] pngWithMetadata(int width, int height) {
        byte[] plain = image(width, height, "png");
        int afterHeader = 8 + 25; // signature and IHDR chunk
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, afterHeader);
        chunk(out, "tEXt", ("Author\0" + SECRET).getBytes(StandardCharsets.ISO_8859_1));
        chunk(out, "iTXt", ("Comment\0\0\0\0\0" + SECRET).getBytes(StandardCharsets.UTF_8));
        chunk(out, "tIME", new byte[] {0x07, (byte) 0xEA, 11, 30, 10, 0, 0});
        out.write(plain, afterHeader, plain.length - afterHeader);
        return out.toByteArray();
    }

    /** A one-page PDF whose document information and XMP carry {@link #SECRET}. */
    public static byte[] pdfWithMetadata() {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            PDDocumentInformation info = new PDDocumentInformation();
            info.setAuthor(SECRET);
            info.setTitle(SECRET);
            document.setDocumentInformation(info);
            PDMetadata metadata = new PDMetadata(document);
            metadata.importXMPMetadata(("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">" + SECRET + "</x:xmpmeta>")
                    .getBytes(StandardCharsets.UTF_8));
            document.getDocumentCatalog().setMetadata(metadata);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A one-page PDF protected with a password. */
    public static byte[] encryptedPdf() {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-synthetic", "user-synthetic",
                    new AccessPermission());
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** An image with a different color in each quarter, so an orientation can be recognized. */
    public static byte[] image(int width, int height, String format) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height / 2);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(width / 2, 0, width - width / 2, height / 2);
        graphics.setColor(Color.GREEN);
        graphics.fillRect(0, height / 2, width, height - height / 2);
        graphics.dispose();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Whether the bytes contain the text, as ASCII. */
    public static boolean contains(byte[] bytes, String text) {
        return new String(bytes, StandardCharsets.ISO_8859_1).contains(text);
    }

    /** Whether a JPEG has an APP1 to APP15 or a comment segment before its image data. */
    public static boolean hasJpegMetadata(byte[] jpeg) {
        int position = 2;
        while (position + 3 < jpeg.length) {
            int marker = jpeg[position + 1] & 0xFF;
            if (marker == 0xDA) {
                return false;
            }
            if ((marker >= 0xE1 && marker <= 0xEF) || marker == 0xFE) {
                return true;
            }
            position += 2 + (((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF));
        }
        return false;
    }

    private static byte[] exif(int orientation) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {'M', 'M', 0, 42, 0, 0, 0, 8}); // big endian, first IFD at 8
        byte[] description = (SECRET + "\0").getBytes(StandardCharsets.US_ASCII);
        int descriptionOffset = 8 + 2 + 2 * 12 + 4;
        out.writeBytes(new byte[] {0, 2});
        // ImageDescription (0x010E), ASCII
        out.writeBytes(new byte[] {0x01, 0x0E, 0, 2});
        out.writeBytes(int32(description.length));
        out.writeBytes(int32(descriptionOffset));
        // Orientation (0x0112), SHORT, 1 value
        out.writeBytes(new byte[] {0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0});
        out.writeBytes(int32(0)); // no next IFD
        out.writeBytes(description);
        return out.toByteArray();
    }

    private static byte[] int32(int value) {
        return new byte[] {(byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    private static void segment(ByteArrayOutputStream out, int marker, byte[] data) {
        int length = data.length + 2;
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) marker, (byte) (length >>> 8), (byte) length});
        out.writeBytes(data);
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.writeBytes(int32(data.length));
        out.writeBytes(typeBytes);
        out.writeBytes(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        out.writeBytes(int32((int) crc.getValue()));
    }

}
