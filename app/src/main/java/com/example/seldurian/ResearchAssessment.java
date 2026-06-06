package com.example.seldurian;

import org.json.JSONObject;

import java.util.Locale;

final class ResearchAssessment {
    final String maturity;
    final String varietyHint;
    final String quality;
    final int qualityScore;
    final String note;

    private ResearchAssessment(String maturity, String varietyHint, String quality, int qualityScore, String note) {
        this.maturity = maturity;
        this.varietyHint = varietyHint;
        this.quality = quality;
        this.qualityScore = qualityScore;
        this.note = note;
    }

    static ResearchAssessment fromFeatures(DurianFeatures f) {
        String maturity;
        if (f.greenRatio > 0.45 || f.brightness < 0.23) {
            maturity = "偏生";
        } else if (f.brownRatio > 0.34 || (f.brightness < 0.32 && f.contrast < 0.13)) {
            maturity = "偏熟或外观老化";
        } else if (f.yellowRatio > 0.34 && f.greenRatio < 0.34 && f.brightness >= 0.34) {
            maturity = "外观成熟";
        } else {
            maturity = "转熟中";
        }

        String varietyHint;
        if (f.elongation > 1.08 && f.ridgeStrength >= 0.42) {
            varietyHint = "长椭圆强棱型，接近金枕/干尧类外观";
        } else if (f.elongation < 0.86 && f.roundness > 0.72) {
            varietyHint = "圆短型，接近青尼类外观";
        } else {
            varietyHint = "品种外观不明显";
        }

        int score = 70;
        score += (int) Math.round(f.yellowRatio * 24);
        score += (int) Math.round(f.ridgeStrength * 14);
        score += (int) Math.round(f.edgeDensity * 60);
        score -= (int) Math.round(f.greenRatio * 22);
        score -= (int) Math.round(f.brownRatio * 28);
        if (f.contrast < 0.10) {
            score -= 10;
        }
        score = Math.max(0, Math.min(100, score));

        String quality;
        if (score >= 82) {
            quality = "外观优";
        } else if (score >= 66) {
            quality = "外观良";
        } else if (score >= 50) {
            quality = "外观一般";
        } else {
            quality = "外观风险高";
        }

        String note = "基于公开研究常用的颜色、形态、边缘/刺纹特征做无训练规则评估；品种只给外观倾向，不等同于品种鉴定。";
        return new ResearchAssessment(maturity, varietyHint, quality, score, note);
    }

    JSONObject toJson() throws Exception {
        JSONObject object = new JSONObject();
        object.put("research_maturity", maturity);
        object.put("research_variety_hint", varietyHint);
        object.put("research_quality", quality);
        object.put("research_quality_score", qualityScore);
        object.put("research_note", note);
        return object;
    }

    String summary() {
        return String.format(Locale.getDefault(),
                "现成研究规则\n成熟度：%s\n品种倾向：%s\n外观质量：%s（%d/100）\n%s",
                maturity, varietyHint, quality, qualityScore, note);
    }
}
