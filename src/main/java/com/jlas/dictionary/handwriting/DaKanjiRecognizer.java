package com.jlas.dictionary.handwriting;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** DaKanji v2 image classifier. The model and labels are loaded on the first nonempty request. */
@Component
public class DaKanjiRecognizer {
    private static final Logger log = LoggerFactory.getLogger(DaKanjiRecognizer.class);
    private static final String ROOT = "/handwriting/dakanji/";
    private static final int EXPECTED_LABELS = 6507;

    // Chosen by DaKanjiRegressionTest over N5-N3 KanjiVG variants.
    public static final RasterSettings DEFAULT_RASTER = new RasterSettings(320, 0.03, true);

    public record Prediction(String character, float probability) {}
    public record RasterSettings(int size, double lineFraction, boolean squarePad) {}

    private volatile OrtSession session;
    private volatile String[] labels;
    private volatile boolean unavailable;
    private boolean warned;

    public List<Prediction> recognize(List<List<double[]>> strokes, int limit) {
        return recognize(strokes, limit, DEFAULT_RASTER);
    }

    /** Package-visible raster option for the slow empirical evaluation. */
    List<Prediction> recognize(List<List<double[]>> strokes, int limit, RasterSettings raster) {
        if (strokes == null || strokes.stream().noneMatch(line -> line != null && !line.isEmpty()) || limit <= 0) {
            return List.of();
        }
        if (!ensureLoaded()) return List.of();
        try {
            float[] pixels = rasterize(strokes, raster);
            if (pixels == null) return List.of();
            int width = (int) pixels[0];
            int height = (int) pixels[1];
            // The first two entries carry dimensions; tensor data starts at offset two.
            try (OnnxTensor tensor = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(),
                    FloatBuffer.wrap(pixels, 2, width * height), new long[]{1, 1, height, width});
                 OrtSession.Result result = session.run(Map.of("image", tensor))) {
                float[] probabilities = ((float[][]) result.get("probs").orElseThrow().getValue())[0];
                PriorityQueue<Integer> best = new PriorityQueue<>(Comparator.comparingDouble(i -> probabilities[i]));
                for (int i = 0; i < probabilities.length; i++) {
                    if (best.size() < limit) best.add(i);
                    else if (probabilities[i] > probabilities[best.peek()]) {
                        best.remove();
                        best.add(i);
                    }
                }
                List<Prediction> predictions = new ArrayList<>(best.size());
                while (!best.isEmpty()) {
                    int i = best.remove();
                    predictions.add(new Prediction(labels[i], probabilities[i]));
                }
                predictions.sort(Comparator.comparingDouble(Prediction::probability).reversed());
                return predictions;
            }
        } catch (Exception | LinkageError e) {
            warnOnce("DaKanji inference failed; using stroke matching", e);
            return List.of();
        }
    }

    public int labelCount() {
        return ensureLoaded() ? labels.length : 0;
    }

    private boolean ensureLoaded() {
        if (session != null) return true;
        if (unavailable) return false;
        synchronized (this) {
            if (session != null) return true;
            if (unavailable) return false;
            OrtSession opened = null;
            try (InputStream model = DaKanjiRecognizer.class.getResourceAsStream(ROOT + "char_classifier.onnx");
                 InputStream labelFile = DaKanjiRecognizer.class.getResourceAsStream(ROOT + "labels.txt");
                 OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
                if (model == null || labelFile == null) throw new IllegalStateException("DaKanji resource missing");
                String text = new String(labelFile.readAllBytes(), StandardCharsets.UTF_8).trim();
                String[] loadedLabels = text.codePoints().mapToObj(Character::toString).toArray(String[]::new);
                opened = OrtEnvironment.getEnvironment().createSession(model.readAllBytes(), options);
                if (!opened.getInputNames().contains("image")) throw new IllegalStateException("DaKanji input missing");
                TensorInfo output = (TensorInfo) opened.getOutputInfo().get("probs").getInfo();
                long[] shape = output.getShape();
                if (loadedLabels.length != EXPECTED_LABELS || shape.length != 2 || shape[1] != loadedLabels.length) {
                    throw new IllegalStateException("DaKanji label/output dimension mismatch");
                }
                labels = loadedLabels;
                session = opened;
                return true;
            } catch (Exception | LinkageError e) {
                if (opened != null) {
                    try { opened.close(); } catch (Exception ignored) { }
                }
                unavailable = true;
                warnOnce("DaKanji unavailable; using stroke matching", e);
                return false;
            }
        }
    }

    private synchronized void warnOnce(String message, Throwable error) {
        if (!warned) {
            warned = true;
            log.warn(message, error);
        }
    }

    @PreDestroy
    public synchronized void close() {
        unavailable = true;
        if (session != null) {
            try { session.close(); } catch (Exception e) { warnOnce("Could not close DaKanji session", e); }
            session = null;
        }
    }

    private static float[] rasterize(List<List<double[]>> strokes, RasterSettings settings) {
        int size = settings.size();
        float width = (float) (size * settings.lineFraction());
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double scale = size / StrokeMatcher.FRAME;
            for (List<double[]> line : strokes) {
                if (line == null || line.isEmpty()) continue;
                Path2D path = new Path2D.Double();
                double[] first = line.get(0);
                path.moveTo(first[0] * scale, first[1] * scale);
                for (int i = 1; i < line.size(); i++) {
                    double[] p = line.get(i);
                    path.lineTo(p[0] * scale, p[1] * scale);
                }
                g.draw(path);
                if (line.size() == 1 || path.getBounds2D().getWidth() + path.getBounds2D().getHeight() < 1) {
                    g.fill(new Ellipse2D.Double(first[0] * scale - width / 2,
                            first[1] * scale - width / 2, width, width));
                }
            }
        } finally {
            g.dispose();
        }
        int minX = size, minY = size, maxX = -1, maxY = -1;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            if (image.getRaster().getSample(x, y, 0) > 0) {
                minX = Math.min(minX, x); minY = Math.min(minY, y);
                maxX = Math.max(maxX, x); maxY = Math.max(maxY, y);
            }
        }
        if (maxX < 0) return null;
        int border = settings.squarePad() ? (int) Math.ceil(Math.max(maxX - minX + 1, maxY - minY + 1) * 0.1)
                : Math.max(1, (int) Math.round(size * 0.03));
        int contentW = maxX - minX + 1, contentH = maxY - minY + 1;
        int outW = (settings.squarePad() ? Math.max(contentW, contentH) : contentW) + border * 2;
        int outH = (settings.squarePad() ? Math.max(contentW, contentH) : contentH) + border * 2;
        int offsetX = border + (outW - border * 2 - contentW) / 2;
        int offsetY = border + (outH - border * 2 - contentH) / 2;
        float[] pixels = new float[2 + outW * outH];
        pixels[0] = outW; pixels[1] = outH;
        for (int y = 0; y < contentH; y++) for (int x = 0; x < contentW; x++) {
            pixels[2 + (y + offsetY) * outW + x + offsetX] = image.getRaster().getSample(x + minX, y + minY, 0);
        }
        return pixels;
    }
}
