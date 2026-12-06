package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.junit.Test;

import java.util.EnumMap;
import java.util.Map;

// 카메라 프레임의 밝기(Y) 칸을 읽는 길(QrCodes.decodeLuminance)을 카메라 없이 확인함.
// QR을 ZXing으로 만들어 밝기 배열로 바꾼 것을 읽음. 실제 카메라로 읽는 것은 확인하지 않음.
public class QrCodesTest {

    private static BitMatrix encode(String text, int size) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 2);
        return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
    }

    private static byte[] toLuminance(BitMatrix m, int frameW, int frameH, boolean rotate90) {
        byte[] data = new byte[frameW * frameH];
        java.util.Arrays.fill(data, (byte) 235);
        int offX = (frameW - m.getWidth()) / 2;
        int offY = (frameH - m.getHeight()) / 2;
        for (int y = 0; y < m.getHeight(); y++) {
            for (int x = 0; x < m.getWidth(); x++) {
                int sx = rotate90 ? m.getHeight() - 1 - y : x;
                int sy = rotate90 ? x : y;
                data[(offY + sy) * frameW + (offX + sx)] = (byte) (m.get(x, y) ? 20 : 235);
            }
        }
        return data;
    }

    @Test
    public void decodesTheLinkQrFromALuminanceFrame() throws Exception {
        String text = LinkCode.toQrText("089783");
        BitMatrix m = encode(text, 300);
        byte[] frame = toLuminance(m, 640, 480, false);
        String decoded = QrCodes.decodeLuminance(frame, 640, 480);
        assertEquals(text, decoded);
        assertEquals("089783", LinkCode.fromQrText(decoded));
    }

    @Test
    public void decodesWhenTheFrameIsRotated() throws Exception {
        String text = LinkCode.toQrText("123456");
        BitMatrix m = encode(text, 300);
        byte[] frame = toLuminance(m, 480, 640, true);
        assertEquals(text, QrCodes.decodeLuminance(frame, 480, 640));
    }

    @Test
    public void emptyFrameHasNoQr() {
        byte[] frame = new byte[320 * 240];
        java.util.Arrays.fill(frame, (byte) 128);
        assertNull(QrCodes.decodeLuminance(frame, 320, 240));
    }

    @Test
    public void anotherAppsQrIsNotOurCode() throws Exception {
        BitMatrix m = encode("https://example.com/hello", 300);
        byte[] frame = toLuminance(m, 640, 480, false);
        String decoded = QrCodes.decodeLuminance(frame, 640, 480);
        assertEquals("https://example.com/hello", decoded);
        assertNull(LinkCode.fromQrText(decoded));
    }
}
