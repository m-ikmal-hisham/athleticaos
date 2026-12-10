package com.athleticaos.backend.services.analytics;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Lightweight user-agent filter that ignores automated crawlers, link previewers,
 * headless browsers, uptime monitors, and HTTP libraries.
 */
@Component
public class VisitorBotFilter {

    private static final List<String> BOT_TOKENS = List.of(
            "bot",
            "crawl",
            "spider",
            "slurp",
            "bingpreview",
            "facebookexternalhit",
            "facebot",
            "whatsapp",
            "telegram",
            "discordbot",
            "twitterbot",
            "linkedinbot",
            "slackbot",
            "applebot",
            "duckduckbot",
            "yandex",
            "baidu",
            "semrush",
            "ahrefs",
            "mj12bot",
            "dotbot",
            "petalbot",
            "bytespider",
            "gptbot",
            "claudebot",
            "anthropic-ai",
            "ccbot",
            "amazonbot",
            "headlesschrome",
            "phantomjs",
            "playwright",
            "puppeteer",
            "selenium",
            "lighthouse",
            "pagespeed",
            "gtmetrix",
            "uptimerobot",
            "pingdom",
            "statuscake",
            "datadog",
            "newrelic",
            "site24x7",
            "curl/",
            "wget/",
            "python-requests",
            "python-urllib",
            "go-http-client",
            "java/",
            "apache-httpclient",
            "okhttp",
            "axios/",
            "node-fetch",
            "undici",
            "scrapy",
            "httpie",
            "postmanruntime"
    );

    public boolean isBot(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return true;
        }
        String lower = userAgent.toLowerCase(Locale.ROOT);
        for (String token : BOT_TOKENS) {
            if (lower.contains(token)) {
                return true;
            }
        }
        return false;
    }
}
