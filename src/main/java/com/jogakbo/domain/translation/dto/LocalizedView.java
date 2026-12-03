package com.jogakbo.domain.translation.dto;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** Server-written phrases of a response record, rewritten for the viewer's language without machine translation. */
public interface LocalizedView {
    void localize(ObjectNode node, String language);
}
