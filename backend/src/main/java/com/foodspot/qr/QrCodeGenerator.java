package com.foodspot.qr;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.util.Map;

@Component
public class QrCodeGenerator {

    public byte[] generatePng(String content, int size) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, 2,
                    EncodeHintType.CHARACTER_SET, "UTF-8"
            );
            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, size, size, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate QR code PNG", ex);
        }
    }

    public byte[] generatePrintablePdf(String restaurantName, String label, String targetUrl) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A5, 36, 36, 42, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20);
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 12);
            Font urlFont = FontFactory.getFont(FontFactory.HELVETICA, 9);

            Paragraph brand = new Paragraph("FoodSpot", brandFont);
            brand.setAlignment(Element.ALIGN_CENTER);
            doc.add(brand);

            Paragraph title = new Paragraph("\n" + restaurantName, titleFont);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);

            Paragraph sub = new Paragraph(label + "\nScan with your phone camera to view the menu, select your table, and order", subFont);
            sub.setAlignment(Element.ALIGN_CENTER);
            sub.setSpacingAfter(18f);
            doc.add(sub);

            byte[] png = generatePng(targetUrl, 340);
            Image qrImg = Image.getInstance(png);
            qrImg.setAlignment(Element.ALIGN_CENTER);
            qrImg.scaleToFit(240, 240);
            doc.add(qrImg);

            Paragraph urlPara = new Paragraph("\n" + targetUrl, urlFont);
            urlPara.setAlignment(Element.ALIGN_CENTER);
            doc.add(urlPara);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate QR code PDF", ex);
        }
    }
}
