package com.wisedata.core.quality;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 漂移指标：KS、PSI（单列数值简化实现） */
public final class DqDriftMath {

    private DqDriftMath() {
    }

    public static double ksStatistic(List<Double> a, List<Double> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        double min = Math.min(min(a), min(b));
        double max = Math.max(max(a), max(b));
        int bins = 10;
        double step = (max - min) / bins;
        if (step <= 0) {
            return 0;
        }
        double maxDiff = 0;
        for (int i = 0; i <= bins; i++) {
            double edge = min + i * step;
            double ca = cdf(a, edge) / a.size();
            double cb = cdf(b, edge) / b.size();
            maxDiff = Math.max(maxDiff, Math.abs(ca - cb));
        }
        return maxDiff;
    }

    public static double psi(List<Double> expected, List<Double> actual) {
        if (expected.isEmpty() || actual.isEmpty()) {
            return 0;
        }
        double min = Math.min(min(expected), min(actual));
        double max = Math.max(max(expected), max(actual));
        int bins = 10;
        double step = (max - min) / bins;
        if (step <= 0) {
            return 0;
        }
        double psi = 0;
        for (int i = 0; i < bins; i++) {
            double lo = min + i * step;
            double hi = lo + step;
            long eCount = countInRange(expected, lo, hi, i == bins - 1);
            long aCount = countInRange(actual, lo, hi, i == bins - 1);
            double ePct = Math.max(1e-6, (double) eCount / expected.size());
            double aPct = Math.max(1e-6, (double) aCount / actual.size());
            psi += (aPct - ePct) * Math.log(aPct / ePct);
        }
        return psi;
    }

    public static Map<String, Double> snapshotNumericStats(List<Double> values) {
        Map<String, Double> m = new HashMap<>();
        if (values.isEmpty()) {
            return m;
        }
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        m.put("mean", sum / values.size());
        m.put("min", min(values));
        m.put("max", max(values));
        return m;
    }

    private static long countInRange(List<Double> values, double lo, double hi, boolean last) {
        return values.stream().filter(v -> v >= lo && (last ? v <= hi : v < hi)).count();
    }

    private static double cdf(List<Double> values, double edge) {
        return values.stream().filter(v -> v <= edge).count();
    }

    private static double min(List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).min().orElse(0);
    }

    private static double max(List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).max().orElse(0);
    }
}