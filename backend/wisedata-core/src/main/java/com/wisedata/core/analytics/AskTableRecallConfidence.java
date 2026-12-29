package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AskEvidencePack;

import java.util.Comparator;
import java.util.List;

/** Schema 召回表级置信度（DataAgent：仅低置信度时提示歧义，不阻断 LLM 选表）。 */
public final class AskTableRecallConfidence {

    private static final double DEFAULT_MIN_RELATIVE_GAP = 0.18;

    private AskTableRecallConfidence() {
    }

    public static boolean isLowConfidence(List<AskEvidencePack.TableRef> tables) {
        return isLowConfidence(tables, DEFAULT_MIN_RELATIVE_GAP);
    }

    /**
     * @param minRelativeGap top1 与 top2 分差占 top1 比例低于该阈值则视为歧义（如 0.18 表示差 &lt; 18%）
     */
    public static boolean isLowConfidence(List<AskEvidencePack.TableRef> tables, double minRelativeGap) {
        if (tables == null || tables.size() < 2) {
            return false;
        }
        List<AskEvidencePack.TableRef> sorted = tables.stream()
                .sorted(Comparator.comparingDouble(AskTableRecallConfidence::scoreOf).reversed())
                .toList();
        double top1 = scoreOf(sorted.getFirst());
        double top2 = scoreOf(sorted.get(1));
        if (top1 <= 0) {
            return sorted.size() >= 3;
        }
        double gap = (top1 - top2) / top1;
        return gap < Math.max(0.05, minRelativeGap);
    }

    public static double scoreOf(AskEvidencePack.TableRef ref) {
        if (ref == null || ref.getRecallScore() == null) {
            return 0;
        }
        return ref.getRecallScore();
    }
}