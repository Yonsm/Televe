package internal.utils;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class QrCode {
    private static final int[] DATA_CODEWORDS = {0, 19, 34, 55, 80};
    private static final int[] EC_CODEWORDS = {0, 7, 10, 15, 20};
    private static final int[] BYTE_CAPACITY = {0, 17, 32, 53, 78};

    private QrCode() {}

    public static Bitmap toBitmap(String text, int sizePx) {
        boolean[][] matrix = encode(text);
        if (matrix == null) return null;
        int quiet = 4;
        int modules = matrix.length + quiet * 2;
        int scale = Math.max(1, sizePx / modules);
        int dim = modules * scale;
        int[] pixels = new int[dim * dim];
        Arrays.fill(pixels, Color.WHITE);
        for (int y = 0; y < matrix.length; y++) {
            for (int x = 0; x < matrix.length; x++) {
                if (!matrix[y][x]) continue;
                int px = (x + quiet) * scale;
                int py = (y + quiet) * scale;
                for (int dy = 0; dy < scale; dy++) {
                    int row = (py + dy) * dim + px;
                    for (int dx = 0; dx < scale; dx++) pixels[row + dx] = Color.BLACK;
                }
            }
        }
        return Bitmap.createBitmap(pixels, dim, dim, Bitmap.Config.ARGB_8888);
    }

    public static boolean[][] encode(String text) {
        if (text == null) return null;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int version = selectVersion(bytes.length);
        if (version < 0) return null;

        int size = version * 4 + 17;
        boolean[][] modules = new boolean[size][size];
        boolean[][] function = new boolean[size][size];

        drawFunctionPatterns(modules, function, version);
        byte[] codewords = buildCodewords(bytes, version);
        drawCodewords(modules, function, codewords);

        int bestMask = 0;
        int bestPenalty = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            applyMask(modules, function, mask);
            drawFormatBits(modules, function, mask);
            int penalty = computePenalty(modules);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                bestMask = mask;
            }
            applyMask(modules, function, mask);
        }
        applyMask(modules, function, bestMask);
        drawFormatBits(modules, function, bestMask);
        return modules;
    }

    private static int selectVersion(int byteLength) {
        for (int v = 1; v < BYTE_CAPACITY.length; v++) {
            if (byteLength <= BYTE_CAPACITY[v]) return v;
        }
        return -1;
    }

    private static byte[] buildCodewords(byte[] data, int version) {
        int dataCount = DATA_CODEWORDS[version];
        int ecCount = EC_CODEWORDS[version];
        byte[] dataBytes = new byte[dataCount];
        int bitPos = 0;
        bitPos = appendBits(dataBytes, bitPos, 0b0100, 4);
        bitPos = appendBits(dataBytes, bitPos, data.length, 8);
        for (byte b : data) bitPos = appendBits(dataBytes, bitPos, b & 0xFF, 8);
        int capacityBits = dataCount * 8;
        int terminator = Math.min(4, capacityBits - bitPos);
        bitPos = appendBits(dataBytes, bitPos, 0, terminator);
        if (bitPos % 8 != 0) bitPos += 8 - (bitPos % 8);
        int padIndex = bitPos / 8;
        for (int i = 0; padIndex < dataCount; padIndex++, i++) {
            dataBytes[padIndex] = (byte) ((i & 1) == 0 ? 0xEC : 0x11);
        }

        byte[] ecBytes = reedSolomonRemainder(dataBytes, reedSolomonDivisor(ecCount));
        byte[] result = new byte[dataCount + ecCount];
        System.arraycopy(dataBytes, 0, result, 0, dataCount);
        System.arraycopy(ecBytes, 0, result, dataCount, ecCount);
        return result;
    }

    private static int appendBits(byte[] buffer, int bitPos, int value, int length) {
        for (int i = length - 1; i >= 0; i--) {
            if (((value >>> i) & 1) != 0) {
                buffer[bitPos >>> 3] |= (byte) (1 << (7 - (bitPos & 7)));
            }
            bitPos++;
        }
        return bitPos;
    }

    private static byte[] reedSolomonDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < result.length; j++) {
                result[j] = (byte) gfMultiply(result[j] & 0xFF, root);
                if (j + 1 < result.length) result[j] ^= result[j + 1];
            }
            root = gfMultiply(root, 0x02);
        }
        return result;
    }

    private static byte[] reedSolomonRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) {
                result[i] ^= (byte) gfMultiply(divisor[i] & 0xFF, factor);
            }
        }
        return result;
    }

    private static int gfMultiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static void drawFunctionPatterns(boolean[][] modules, boolean[][] function, int version) {
        int size = modules.length;
        for (int i = 0; i < size; i++) {
            setFunction(modules, function, 6, i, (i & 1) == 0);
            setFunction(modules, function, i, 6, (i & 1) == 0);
        }
        drawFinderPattern(modules, function, 3, 3);
        drawFinderPattern(modules, function, size - 4, 3);
        drawFinderPattern(modules, function, 3, size - 4);
        if (version >= 2) drawAlignmentPattern(modules, function, size - 7, size - 7);
        drawFormatBits(modules, function, 0);
    }

    private static void drawFinderPattern(boolean[][] modules, boolean[][] function, int cx, int cy) {
        int size = modules.length;
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int x = cx + dx;
                int y = cy + dy;
                if (x < 0 || x >= size || y < 0 || y >= size) continue;
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                setFunction(modules, function, x, y, dist != 2 && dist != 4);
            }
        }
    }

    private static void drawAlignmentPattern(boolean[][] modules, boolean[][] function, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                setFunction(modules, function, cx + dx, cy + dy, dist != 1);
            }
        }
    }

    private static void drawFormatBits(boolean[][] modules, boolean[][] function, int mask) {
        int size = modules.length;
        int data = (1 << 3) | mask; // ECC level L = 01
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = ((data << 10) | rem) ^ 0x5412;

        for (int i = 0; i <= 5; i++) setFunction(modules, function, 8, i, ((bits >>> i) & 1) != 0);
        setFunction(modules, function, 8, 7, ((bits >>> 6) & 1) != 0);
        setFunction(modules, function, 8, 8, ((bits >>> 7) & 1) != 0);
        setFunction(modules, function, 7, 8, ((bits >>> 8) & 1) != 0);
        for (int i = 9; i < 15; i++) setFunction(modules, function, 14 - i, 8, ((bits >>> i) & 1) != 0);

        for (int i = 0; i < 8; i++) setFunction(modules, function, size - 1 - i, 8, ((bits >>> i) & 1) != 0);
        for (int i = 8; i < 15; i++) setFunction(modules, function, 8, size - 15 + i, ((bits >>> i) & 1) != 0);
        setFunction(modules, function, 8, size - 8, true);
    }

    private static void setFunction(boolean[][] modules, boolean[][] function, int x, int y, boolean dark) {
        modules[y][x] = dark;
        function[y][x] = true;
    }

    private static void drawCodewords(boolean[][] modules, boolean[][] function, byte[] codewords) {
        int size = modules.length;
        int bitIndex = 0;
        int totalBits = codewords.length * 8;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                int y = ((right + 1) & 2) == 0 ? size - 1 - vert : vert;
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    if (!function[y][x]) {
                        boolean dark = bitIndex < totalBits
                                && (((codewords[bitIndex >>> 3] >>> (7 - (bitIndex & 7))) & 1) != 0);
                        modules[y][x] = dark;
                        bitIndex++;
                    }
                }
            }
        }
    }

    private static void applyMask(boolean[][] modules, boolean[][] function, int mask) {
        int size = modules.length;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (function[y][x]) continue;
                boolean invert;
                switch (mask) {
                    case 0: invert = (x + y) % 2 == 0; break;
                    case 1: invert = y % 2 == 0; break;
                    case 2: invert = x % 3 == 0; break;
                    case 3: invert = (x + y) % 3 == 0; break;
                    case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: invert = (x * y) % 2 + (x * y) % 3 == 0; break;
                    case 6: invert = ((x * y) % 2 + (x * y) % 3) % 2 == 0; break;
                    default: invert = ((x + y) % 2 + (x * y) % 3) % 2 == 0; break;
                }
                if (invert) modules[y][x] = !modules[y][x];
            }
        }
    }

    private static int computePenalty(boolean[][] modules) {
        int size = modules.length;
        int penalty = 0;
        for (int i = 0; i < size; i++) {
            int hRun = 1, vRun = 1;
            for (int j = 1; j < size; j++) {
                hRun = modules[i][j] == modules[i][j - 1] ? hRun + 1 : 1;
                if (hRun == 5) penalty += 3; else if (hRun > 5) penalty++;
                vRun = modules[j][i] == modules[j - 1][i] ? vRun + 1 : 1;
                if (vRun == 5) penalty += 3; else if (vRun > 5) penalty++;
            }
        }
        int dark = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (modules[y][x]) dark++;
                if (x + 1 < size && y + 1 < size) {
                    boolean c = modules[y][x];
                    if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) {
                        penalty += 3;
                    }
                }
            }
        }
        int total = size * size;
        int k = Math.abs(dark * 20 - total * 10) / total;
        penalty += k * 10;
        return penalty;
    }
}
