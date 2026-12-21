package ec.rehabelite.clinicalrecords.application;

import ec.rehabelite.shared.config.AppProperties;
import ec.rehabelite.shared.domain.BusinessRuleException;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.stereotype.Component;

/**
 * Checks and cleans a file attached to an exam (MEJ-11) before it is encrypted and stored:
 * <ul>
 * <li>the type comes from the first bytes (PDF, JPEG or PNG), never from the name or the browser, and the extension of
 * the name must match it (422);</li>
 * <li>the file must be readable: PDFBox for a PDF, which cannot be encrypted, and ImageIO for an image (422);</li>
 * <li>the metadata is removed (D69): the document information and the XMP of a PDF; the APP1 to APP15 segments
 * (EXIF, XMP, ICC, IPTC...) and the comments of a JPEG, without recompressing it, keeping its EXIF orientation apart
 * so the viewer can apply it (the Adobe APP14 segment stays: it says how to decode the colors, it is not metadata);
 * and the eXIf, tEXt, zTXt, iTXt and tIME chunks of a PNG;</li>
 * <li>an image larger than {@code app.exams.max-image-side} on its longest side is reduced to it (adjustment 2), and a
 * JPEG is then written again with {@code app.exams.jpeg-quality}, with the orientation already applied.</li>
 * </ul>
 * Nothing is written to disk: everything happens in memory.
 */
@Component
class ExamFileProcessor {

    static final String PDF = "application/pdf";
    static final String JPEG = "image/jpeg";
    static final String PNG = "image/png";

    /** A larger image is refused before decoding it: a few KB of PNG can declare billions of pixels. */
    static final long MAX_PIXELS = 80_000_000L;

    static final String UNSUPPORTED_TYPE = "Solo se admiten archivos PDF, JPG o PNG.";
    static final String EXTENSION_MISMATCH =
            "La extensión del archivo no coincide con su contenido. Adjunte el archivo original (PDF, JPG o PNG).";
    static final String ENCRYPTED_PDF =
            "El PDF está protegido con contraseña o cifrado. Adjunte una copia sin protección.";
    static final String UNREADABLE_PDF = "El PDF está dañado o no se puede leer.";
    static final String UNREADABLE_IMAGE = "La imagen está dañada o no se puede leer.";
    static final String TOO_MANY_PIXELS = "La imagen es demasiado grande: tiene más de 80 megapíxeles.";
    static final String EMPTY_FILE = "El archivo está vacío.";

    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final Set<String> PNG_METADATA_CHUNKS = Set.of("eXIf", "tEXt", "zTXt", "iTXt", "tIME");

    private final AppProperties.Exams settings;

    ExamFileProcessor(AppProperties properties) {
        this.settings = properties.exams();
    }

    /** A file ready to be encrypted: its type, the extension of its download name, its bytes and its orientation. */
    record ProcessedFile(String contentType, String extension, byte[] content, int exifOrientation) {

        /** The content is compared by its bytes, not by the array instance. */
        @Override
        public boolean equals(Object other) {
            return other instanceof ProcessedFile file && contentType.equals(file.contentType)
                    && extension.equals(file.extension) && Arrays.equals(content, file.content)
                    && exifOrientation == file.exifOrientation;
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(contentType, extension, exifOrientation) + Arrays.hashCode(content);
        }

        /** Never print the bytes. */
        @Override
        public String toString() {
            return "ProcessedFile[" + contentType + ", " + content.length + " bytes]";
        }
    }

    /**
     * @param originalName the name the user gave the file, only to compare its extension
     * @throws InvalidRequestException if the file is empty
     * @throws BusinessRuleException if the type is not admitted, does not match the extension or cannot be read
     */
    ProcessedFile process(String originalName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new InvalidRequestException(EMPTY_FILE);
        }
        String contentType = detect(bytes);
        requireMatchingExtension(originalName, contentType);
        return switch (contentType) {
            case PDF -> new ProcessedFile(PDF, "pdf", cleanPdf(bytes), 1);
            case JPEG -> jpeg(bytes);
            default -> png(bytes);
        };
    }

    static String detect(byte[] bytes) {
        if (startsWith(bytes, PDF_SIGNATURE)) {
            return PDF;
        }
        if (bytes.length > 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return JPEG;
        }
        if (startsWith(bytes, PNG_SIGNATURE)) {
            return PNG;
        }
        throw new BusinessRuleException(UNSUPPORTED_TYPE);
    }

    private static void requireMatchingExtension(String originalName, String contentType) {
        String name = originalName == null ? "" : originalName.toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1);
        boolean matches = switch (contentType) {
            case PDF -> extension.equals("pdf");
            case JPEG -> extension.equals("jpg") || extension.equals("jpeg");
            default -> extension.equals("png");
        };
        if (!matches) {
            throw new BusinessRuleException(EXTENSION_MISMATCH);
        }
    }

    // ---------------------------------------------------------------- PDF

    private static byte[] cleanPdf(byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new BusinessRuleException(ENCRYPTED_PDF);
            }
            if (document.getNumberOfPages() == 0) {
                throw new BusinessRuleException(UNREADABLE_PDF);
            }
            document.getDocument().getTrailer().removeItem(COSName.INFO);
            document.getDocumentCatalog().getCOSObject().removeItem(COSName.METADATA);
            ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
            document.save(out);
            return out.toByteArray();
        } catch (InvalidPasswordException e) {
            throw new BusinessRuleException(ENCRYPTED_PDF);
        } catch (IOException | RuntimeException e) {
            if (e instanceof BusinessRuleException rule) {
                throw rule;
            }
            throw new BusinessRuleException(UNREADABLE_PDF);
        }
    }

    // ---------------------------------------------------------------- JPEG

    private ProcessedFile jpeg(byte[] bytes) {
        StrippedJpeg stripped = stripJpeg(bytes);
        Dimensions size = dimensions(stripped.content());
        if (size.longestSide() <= settings.maxImageSide()) {
            decode(stripped.content(), 1);
            return new ProcessedFile(JPEG, "jpg", stripped.content(), stripped.orientation());
        }
        BufferedImage image = oriented(scaled(decode(stripped.content(), subsampling(size)), false),
                stripped.orientation());
        return new ProcessedFile(JPEG, "jpg", writeJpeg(image), 1);
    }

    record StrippedJpeg(byte[] content, int orientation) {

        /** The content is compared by its bytes, not by the array instance. */
        @Override
        public boolean equals(Object other) {
            return other instanceof StrippedJpeg jpeg && Arrays.equals(content, jpeg.content)
                    && orientation == jpeg.orientation;
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(content) + orientation;
        }

        /** Never print the bytes. */
        @Override
        public String toString() {
            return "StrippedJpeg[" + content.length + " bytes, orientation " + orientation + "]";
        }
    }

    /**
     * Copies the segments of a JPEG up to the image data, without APP1 to APP15 (except the Adobe APP14) and comments;
     * the image data is copied as it is. Reads the EXIF orientation first.
     */
    static StrippedJpeg stripJpeg(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        out.write(0xFF);
        out.write(0xD8);
        int orientation = 1;
        int position = 2;
        while (true) {
            if (position + 1 >= bytes.length || (bytes[position] & 0xFF) != 0xFF) {
                throw new BusinessRuleException(UNREADABLE_IMAGE);
            }
            int marker = bytes[position + 1] & 0xFF;
            if (marker == 0xFF) {
                position++; // fill byte
                continue;
            }
            if (marker == 0xD9 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                out.write(bytes, position, 2); // a marker without length
                position += 2;
                if (marker == 0xD9) {
                    break;
                }
                continue;
            }
            if (position + 3 >= bytes.length) {
                throw new BusinessRuleException(UNREADABLE_IMAGE);
            }
            int length = ((bytes[position + 2] & 0xFF) << 8) | (bytes[position + 3] & 0xFF);
            int end = position + 2 + length;
            if (length < 2 || end > bytes.length) {
                throw new BusinessRuleException(UNREADABLE_IMAGE);
            }
            if (marker == 0xDA) {
                // Start of scan: the rest is the image data and the markers between scans
                out.write(bytes, position, bytes.length - position);
                break;
            }
            boolean application = marker >= 0xE1 && marker <= 0xEF;
            boolean adobe = marker == 0xEE && startsWithAt(bytes, position + 4, end, "Adobe");
            if (marker == 0xE1 && orientation == 1) {
                orientation = exifOrientation(bytes, position + 4, end);
            }
            if ((application && !adobe) || marker == 0xFE) {
                position = end;
                continue;
            }
            out.write(bytes, position, end - position);
            position = end;
        }
        return new StrippedJpeg(out.toByteArray(), orientation);
    }

    /** The orientation tag (0x0112) of the first IFD of an EXIF segment, or 1 if it is missing or malformed. */
    static int exifOrientation(byte[] bytes, int start, int end) {
        if (!startsWithAt(bytes, start, end, "Exif\0\0")) {
            return 1;
        }
        int tiff = start + 6;
        if (tiff + 8 > end) {
            return 1;
        }
        boolean little = bytes[tiff] == 'I' && bytes[tiff + 1] == 'I';
        boolean big = bytes[tiff] == 'M' && bytes[tiff + 1] == 'M';
        if (!little && !big) {
            return 1;
        }
        long ifd = tiff + unsigned32(bytes, tiff + 4, little);
        if (ifd + 2 > end) {
            return 1;
        }
        int entries = unsigned16(bytes, (int) ifd, little);
        for (int i = 0; i < entries; i++) {
            int entry = (int) ifd + 2 + i * 12;
            if (entry + 12 > end) {
                return 1;
            }
            if (unsigned16(bytes, entry, little) == 0x0112) {
                int value = unsigned16(bytes, entry + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private byte[] writeJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(settings.jpegQuality());
            writer.write(null, new IIOImage(image, null, null), param);
            stream.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
    }

    /** Applies an EXIF orientation (1 to 8) to the pixels, so the written image needs none. */
    static BufferedImage oriented(BufferedImage image, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return image;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        boolean swaps = orientation >= 5;
        BufferedImage result = new BufferedImage(swaps ? h : w, swaps ? w : h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = image.getRGB(x, y);
                switch (orientation) {
                    case 2 -> result.setRGB(w - 1 - x, y, rgb);
                    case 3 -> result.setRGB(w - 1 - x, h - 1 - y, rgb);
                    case 4 -> result.setRGB(x, h - 1 - y, rgb);
                    case 5 -> result.setRGB(y, x, rgb);
                    case 6 -> result.setRGB(h - 1 - y, x, rgb);
                    case 7 -> result.setRGB(h - 1 - y, w - 1 - x, rgb);
                    default -> result.setRGB(y, w - 1 - x, rgb);
                }
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- PNG

    private ProcessedFile png(byte[] bytes) {
        byte[] stripped = stripPng(bytes);
        Dimensions size = dimensions(stripped);
        if (size.longestSide() <= settings.maxImageSide()) {
            decode(stripped, 1);
            return new ProcessedFile(PNG, "png", stripped, 1);
        }
        BufferedImage image = decode(stripped, subsampling(size));
        BufferedImage smaller = scaled(image, image.getColorModel().hasAlpha());
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(smaller, "png", out);
            return new ProcessedFile(PNG, "png", out.toByteArray(), 1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Copies the chunks of a PNG without its metadata chunks, up to IEND. */
    static byte[] stripPng(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        out.write(bytes, 0, PNG_SIGNATURE.length);
        int position = PNG_SIGNATURE.length;
        while (true) {
            if (position + 12 > bytes.length) {
                throw new BusinessRuleException(UNREADABLE_IMAGE);
            }
            long length = unsigned32(bytes, position, false);
            if (length > bytes.length - position - 12L) {
                throw new BusinessRuleException(UNREADABLE_IMAGE);
            }
            String type = new String(bytes, position + 4, 4, StandardCharsets.US_ASCII);
            int end = position + 12 + (int) length;
            if (!PNG_METADATA_CHUNKS.contains(type)) {
                out.write(bytes, position, end - position);
            }
            position = end;
            if (type.equals("IEND")) {
                return out.toByteArray();
            }
        }
    }

    // ---------------------------------------------------------------- images

    record Dimensions(int width, int height) {

        int longestSide() {
            return Math.max(width, height);
        }
    }

    private static Dimensions dimensions(byte[] bytes) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            ImageReader reader = reader(input);
            try {
                reader.setInput(input, true, true);
                Dimensions size = new Dimensions(reader.getWidth(0), reader.getHeight(0));
                if (size.width() <= 0 || size.height() <= 0) {
                    throw new BusinessRuleException(UNREADABLE_IMAGE);
                }
                if ((long) size.width() * size.height() > MAX_PIXELS) {
                    throw new BusinessRuleException(TOO_MANY_PIXELS);
                }
                return size;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            throw unreadable(e);
        }
    }

    /** Decodes the image, reading one of every {@code step} pixels in each direction (1: all of them). */
    private static BufferedImage decode(byte[] bytes, int step) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            ImageReader reader = reader(input);
            try {
                reader.setInput(input, true, true);
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                BufferedImage image = reader.read(0, param);
                if (image == null) {
                    throw new BusinessRuleException(UNREADABLE_IMAGE);
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            throw unreadable(e);
        }
    }

    private static ImageReader reader(ImageInputStream input) {
        if (input == null) {
            throw new BusinessRuleException(UNREADABLE_IMAGE);
        }
        Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
        if (!readers.hasNext()) {
            throw new BusinessRuleException(UNREADABLE_IMAGE);
        }
        return readers.next();
    }

    private static BusinessRuleException unreadable(Exception e) {
        return e instanceof BusinessRuleException rule ? rule : new BusinessRuleException(UNREADABLE_IMAGE);
    }

    /** Reads a very large image at a fraction of its size, still at least twice the final size, to save memory. */
    private int subsampling(Dimensions size) {
        return Math.max(1, size.longestSide() / (settings.maxImageSide() * 2));
    }

    /** The image reduced to the maximum side, halving it step by step so the result stays sharp. */
    private BufferedImage scaled(BufferedImage image, boolean alpha) {
        int max = settings.maxImageSide();
        double ratio = Math.min(1.0, (double) max / Math.max(image.getWidth(), image.getHeight()));
        int targetWidth = Math.max(1, (int) Math.round(image.getWidth() * ratio));
        int targetHeight = Math.max(1, (int) Math.round(image.getHeight() * ratio));
        int type = alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage current = image;
        int width = image.getWidth();
        int height = image.getHeight();
        do {
            width = Math.max(targetWidth, width / 2);
            height = Math.max(targetHeight, height / 2);
            BufferedImage next = new BufferedImage(width, height, type);
            Graphics2D graphics = next.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                graphics.drawImage(current, 0, 0, width, height, null);
            } finally {
                graphics.dispose();
            }
            current = next;
        } while (width != targetWidth || height != targetHeight);
        return current;
    }

    // ---------------------------------------------------------------- bytes

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        return bytes.length >= prefix.length && Arrays.equals(bytes, 0, prefix.length, prefix, 0, prefix.length);
    }

    private static boolean startsWithAt(byte[] bytes, int start, int end, String prefix) {
        byte[] expected = prefix.getBytes(StandardCharsets.US_ASCII);
        return start + expected.length <= end
                && Arrays.equals(bytes, start, start + expected.length, expected, 0, expected.length);
    }

    private static int unsigned16(byte[] bytes, int at, boolean little) {
        int a = bytes[at] & 0xFF;
        int b = bytes[at + 1] & 0xFF;
        return little ? (b << 8) | a : (a << 8) | b;
    }

    private static long unsigned32(byte[] bytes, int at, boolean little) {
        long value = 0;
        for (int i = 0; i < 4; i++) {
            int shift = little ? 8 * i : 8 * (3 - i);
            value |= (long) (bytes[at + i] & 0xFF) << shift;
        }
        return value;
    }

}
