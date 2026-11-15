package com.jogakbo.domain.terms.dto.response;

import java.util.List;

public record TermsResponse(List<TermsItem> terms) {

    public record TermsItem(String termsId, String title, boolean required, boolean canView, String content) {}
}
