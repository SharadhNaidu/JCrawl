package jcrawl;

import java.util.LinkedHashSet;
import java.util.Set;

class ExtractionResult {
    Set<String> pages = new LinkedHashSet<>();
    Set<String> stylesheets = new LinkedHashSet<>();
    Set<String> scripts = new LinkedHashSet<>();
    Set<String> images = new LinkedHashSet<>();
    Set<String> other = new LinkedHashSet<>();

    Set<String> all() {
        Set<String> combined = new LinkedHashSet<>();
        combined.addAll(pages);
        combined.addAll(stylesheets);
        combined.addAll(scripts);
        combined.addAll(images);
        combined.addAll(other);
        return combined;
    }
}
