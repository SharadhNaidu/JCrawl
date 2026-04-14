package jcrawl;

import java.util.LinkedHashSet;
import java.util.Set;

class CssExtractionResult {
    final Set<String> assets = new LinkedHashSet<>();
    final Set<String> imports = new LinkedHashSet<>();

    int totalCount() {
        return assets.size() + imports.size();
    }
}
