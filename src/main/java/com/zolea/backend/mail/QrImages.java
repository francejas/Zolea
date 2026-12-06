package com.zolea.backend.mail;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

/**
 * El QR de una entrada como imagen PNG, para incrustarlo en el email (GH-98).
 *
 * <p>Tiene que ser <b>el mismo QR que muestra la app</b> (el componente {@code guest-qr} del front):
 * el contenido es el {@code qrToken} del huésped, tal cual, sin prefijo ni dirección; la corrección
 * es M y el margen, dos módulos. La validación de la entrada lee ese mismo texto. Los colores son los
 * de la entrada: tinta sobre espuma.
 */
public final class QrImages {

    /** Tinta ({@code --color-ink} de tokens.css). */
    private static final int INK = 0x482A1D;
    /** Espuma ({@code --color-foam} de tokens.css). */
    private static final int FOAM = 0xFFFCF6;

    /** Como el front: margen de dos módulos y corrección M. */
    static final int MARGIN = 2;
    static final ErrorCorrectionLevel CORRECTION = ErrorCorrectionLevel.M;

    private QrImages() {
    }

    /**
     * El PNG del QR con ese contenido, de {@code size} píxeles de lado como mínimo (si los módulos no
     * entran, la imagen sale más grande).
     */
    public static byte[] png(String content, int size) {
        BitMatrix matrix = matrix(content, size);
        BufferedImage image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < matrix.getWidth(); x++) {
            for (int y = 0; y < matrix.getHeight(); y++) {
                image.setRGB(x, y, matrix.get(x, y) ? INK : FOAM);
            }
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** La matriz del QR, con las mismas opciones que usa el front. */
    public static BitMatrix matrix(String content, int size) {
        try {
            return new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size,
                    Map.of(EncodeHintType.ERROR_CORRECTION, CORRECTION,
                            EncodeHintType.MARGIN, MARGIN,
                            EncodeHintType.CHARACTER_SET, "UTF-8"));
        } catch (WriterException e) {
            throw new IllegalArgumentException("No se pudo armar el QR", e);
        }
    }
}
