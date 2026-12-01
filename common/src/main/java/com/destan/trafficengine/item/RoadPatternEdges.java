package com.destan.trafficengine.item;

import com.destan.trafficengine.Constants;
import com.destan.trafficengine.data.PixelPattern;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import net.minecraft.core.Direction;

/** Cached opaque intervals on each edge of a catalog stencil, in world-axis order. */
final class RoadPatternEdges {
    record Span(double from, double to) {
        double center() { return (from + to) * .5; }
        double width() { return to - from; }
    }

    private interface Mask { boolean painted(int x, int z); }
    private static final Map<Integer, List<List<Span>>> CATALOG = new ConcurrentHashMap<>();
    private static final String ASSETS = "/assets/trafficengine/textures/block/patterns/";

    private RoadPatternEdges() {}

    static List<Span> catalog(int id, Direction facing, Direction edge) {
        if (id <= 0 || id >= Constants.MAX_ASPHALT_PATTERNS) return List.of();
        var profiles = CATALOG.computeIfAbsent(id, RoadPatternEdges::read);
        return profiles.isEmpty() ? List.of() : profiles.get(index(facing) * 4 + index(edge));
    }

    static List<Span> custom(PixelPattern pattern, Direction facing, Direction edge) {
        return spans(PixelPattern.SIZE, index(facing), index(edge), pattern::pixel);
    }

    private static List<List<Span>> read(int id) {
        try (var source = RoadPatternEdges.class.getResourceAsStream(ASSETS + id + ".png")) {
            if (source == null) return List.of();
            try (var input = new MemoryCacheImageInputStream(source)) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) return List.of();
                var reader = readers.next();
                java.awt.image.BufferedImage image;
                try {
                    reader.setInput(input, true, true);
                    int size = reader.getWidth(0);
                    if (size != reader.getHeight(0) || size > 64) return List.of();
                    image = reader.read(0);
                } finally {
                    reader.dispose();
                }
                List<List<Span>> profiles = new ArrayList<>(16);
                for (int facing = 0; facing < 4; facing++) {
                    for (int side = 0; side < 4; side++) {
                        profiles.add(spans(image.getWidth(), facing, side, (x, z) -> (image.getRGB(x, z) >>> 24) >= 128));
                    }
                }
                return List.copyOf(profiles);
            }
        } catch (IOException ignored) {
            return List.of();
        }
    }

    private static List<Span> spans(int size, int turns, int side, Mask mask) {
        List<Span> spans = new ArrayList<>(2);
        int start = -1;
        for (int i = 0; i < size; i++) {
            int x = side == 1 ? size - 1 : side == 3 ? 0 : i;
            int z = side == 2 ? size - 1 : side == 0 ? 0 : i;
            // Undo the blockstate's clockwise rotation before sampling its texture.
            for (int n = 0; n < turns; n++) {
                int oldX = x;
                x = z;
                z = size - 1 - oldX;
            }
            if (mask.painted(x, z)) {
                if (start < 0) start = i;
            } else if (start >= 0) {
                spans.add(new Span(start / (double) size, i / (double) size));
                start = -1;
            }
        }
        if (start >= 0) spans.add(new Span(start / (double) size, 1));
        return List.copyOf(spans);
    }

    private static int index(Direction direction) {
        return switch (direction) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException("A road edge must be horizontal");
        };
    }
}
