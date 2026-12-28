package com.mycompany.tiktok;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

final class FollowDetector {
    static Point first(BufferedImage screen) throws IOException {
        BufferedImage reference;
        try (InputStream input = FollowDetector.class.getResourceAsStream("/follow.png")) {
            if (input == null) {
                throw new IOException("Missing follow.png");
            }
            reference = ImageIO.read(input);
        }
        int width = screen.getWidth();
        int height = screen.getHeight();
        boolean[] pink = new boolean[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = screen.getRGB(x, y);
                pink[y * width + x] = ((rgb >> 16) & 255) > 195
                        && green(rgb) < 110 && (rgb & 255) >= 45 && (rgb & 255) < 155;
            }
        }
        for (int i = 0; i < pink.length; i++) {
            if (!pink[i]) {
                continue;
            }
            Rectangle bounds = component(pink, width, i);
            if (bounds.width >= 32 && bounds.height >= 12 && matches(screen, bounds, reference)) {
                return new Point(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
            }
        }
        return null;
    }

    private static Rectangle component(boolean[] pink, int width, int start) {
        Rectangle bounds = new Rectangle(start % width, start / width, 1, 1);
        ArrayDeque<Integer> pending = new ArrayDeque<>();
        pending.add(start);
        pink[start] = false;
        while (!pending.isEmpty()) {
            int index = pending.remove();
            int x = index % width;
            bounds.add(x + 1, index / width + 1);
            if (x > 0) enqueue(pink, pending, index - 1);
            if (x + 1 < width) enqueue(pink, pending, index + 1);
            if (index >= width) enqueue(pink, pending, index - width);
            if (index + width < pink.length) enqueue(pink, pending, index + width);
        }
        return bounds;
    }

    private static void enqueue(boolean[] pink, ArrayDeque<Integer> pending, int index) {
        if (pink[index]) {
            pink[index] = false;
            pending.add(index);
        }
    }

    private static int green(int rgb) {
        return (rgb >> 8) & 255;
    }

    private static boolean matches(BufferedImage screen, Rectangle bounds, BufferedImage reference) {
        // Normalize each axis independently. Green distinguishes white lettering from pink.
        int error = 0;
        int width = reference.getWidth();
        int height = reference.getHeight();
        for (int y = 0; y < height; y++) {
            int sy = bounds.y + (int) ((y + 0.5) * bounds.height / height);
            for (int x = 0; x < width; x++) {
                int sx = bounds.x + (int) ((x + 0.5) * bounds.width / width);
                error += Math.abs(green(screen.getRGB(sx, sy)) - green(reference.getRGB(x, y)));
            }
        }
        return error < 30 * width * height;
    }
}
