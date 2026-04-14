package jcrawl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

class HttpResponse {
    int statusCode;
    Map<String, List<String>> headers = new HashMap<>();
    byte[] body;
    String contentType;
    String finalUrl;
    String errorMessage;
    boolean skipped;
}
