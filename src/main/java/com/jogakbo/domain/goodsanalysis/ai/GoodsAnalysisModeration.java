package com.jogakbo.domain.goodsanalysis.ai;

import java.util.List;

public interface GoodsAnalysisModeration {
    record Verdict(boolean flagged, List<String> categories, String status) {}
    Verdict check(String input);
}
