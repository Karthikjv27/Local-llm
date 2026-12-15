package com.localllm.locie.search;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
public class WebSearchController {

    private final WebSearchService search;

    public WebSearchController(WebSearchService search) {
        this.search = search;
    }

    /** Which engine the chat will use, so Settings can show it or warn when none is ready. */
    @GetMapping("/status")
    public SearchStatus status() {
        return search.status();
    }
}
