package com.android.launcher3.applibrary.model;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.text.TextUtils;

import com.android.launcher3.model.data.AppInfo;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Resolves package metadata once per model rebuild, with per-activity keyword fallbacks. */
final class AppCategoryEngine {
    private final Context mContext;
    private final Map<String, AppCategory> mPackageCategories = new HashMap<>();

    AppCategoryEngine(Context context) {
        mContext = context;
    }

    AppCategory getCategoryForApp(AppInfo appInfo) {
        if (appInfo == null || appInfo.componentName == null) return AppCategory.OTHER;
        String packageName = appInfo.componentName.getPackageName();
        AppCategory category = mPackageCategories.get(packageName);
        if (category == null) {
            category = resolvePackageCategory(mContext, packageName);
            mPackageCategories.put(packageName, category);
        }
        return category == AppCategory.OTHER
                ? classifyByKeywords(buildSearchString(appInfo)) : category;
    }

    private static AppCategory resolvePackageCategory(Context context, String packageName) {
        if (context != null && !TextUtils.isEmpty(packageName)) {
            try {
                PackageManager pm = context.getPackageManager();
                ApplicationInfo ai = pm.getApplicationInfo(packageName, 0);
                if (ai != null) {
                    if ((ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0) {
                        return AppCategory.GAMES;
                    }
                    int category = ai.category;
                    switch (category) {
                        case ApplicationInfo.CATEGORY_GAME:
                            return AppCategory.GAMES;
                        case ApplicationInfo.CATEGORY_AUDIO:
                            return AppCategory.MUSIC;
                        case ApplicationInfo.CATEGORY_VIDEO:
                            return AppCategory.VIDEO;
                        case ApplicationInfo.CATEGORY_IMAGE:
                            return AppCategory.PHOTOGRAPHY;
                        case ApplicationInfo.CATEGORY_SOCIAL:
                            return AppCategory.SOCIAL;
                        case ApplicationInfo.CATEGORY_NEWS:
                            return AppCategory.NEWS;
                        case ApplicationInfo.CATEGORY_MAPS:
                            return AppCategory.NAVIGATION;
                        case ApplicationInfo.CATEGORY_PRODUCTIVITY:
                            return AppCategory.PRODUCTIVITY;
                        case ApplicationInfo.CATEGORY_ACCESSIBILITY:
                            return AppCategory.TOOLS;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        return AppCategory.OTHER;
    }

    private static String buildSearchString(AppInfo appInfo) {
        StringBuilder sb = new StringBuilder();
        if (appInfo.title != null) {
            sb.append(appInfo.title).append(" ");
        }
        if (appInfo.componentName != null) {
            sb.append(appInfo.componentName.getPackageName()).append(" ");
            sb.append(appInfo.componentName.getClassName()).append(" ");
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private static final String[] GAMES_KEYWORDS = {
            "game", "arcade", "puzzle", "action", "rpg", "steam", "epicgames",
            "roblox", "minecraft", "chess", "poker", "casino", "shooter", "quest", "play.games"
    };
    private static final String[] COMMUNICATION_KEYWORDS = {
            "dialer", "phone", "messaging", "message", "sms", "mms", "contacts",
            "call", "talk", "chat", "email", "mail", "gmail", "outlook", "zoom", "teams",
            "meet", "whatsapp", "signal", "viber", "skype", "telegram", "messenger"
    };
    private static final String[] SOCIAL_KEYWORDS = {
            "facebook", "instagram", "twitter", "tiktok", "snapchat", "reddit",
            "linkedin", "discord", "threads", "wechat", "mastodon", "bluesky", "pinterest",
            "tumblr", "social", "community", "feed", "post"
    };
    private static final String[] FINANCE_KEYWORDS = {
            "bank", "wallet", "pay", "paypal", "venmo", "cash", "crypto",
            "bitcoin", "binance", "coinbase", "invest", "stock", "trade", "robinhood",
            "tax", "mint", "credit", "finance", "money", "banking", "ledger"
    };
    private static final String[] SHOPPING_KEYWORDS = {
            "shop", "store", "amazon", "ebay", "walmart", "target", "aliexpress",
            "temu", "etsy", "buy", "cart", "market", "deal", "coupon", "retail", "flipkart",
            "shein", "shopping"
    };
    private static final String[] ENTERTAINMENT_KEYWORDS = {
            "netflix", "hulu", "disney", "hbo", "max", "primevideo", "tv",
            "movie", "stream", "cinema", "theater", "twitch", "plex", "crunchyroll", "imdb",
            "entertainment", "media"
    };
    private static final String[] PHOTOGRAPHY_KEYWORDS = {
            "camera", "photo", "gallery", "image", "picture", "snapseed",
            "lightroom", "vsco", "photoshop", "filter", "retouch", "lens", "capture"
    };
    private static final String[] VIDEO_KEYWORDS = {
            "video", "player", "vlc", "youtube", "capcut", "inshot",
            "recorder", "broadcast", "studio", "editor", "clip", "cut"
    };
    private static final String[] MUSIC_KEYWORDS = {
            "music", "audio", "spotify", "soundcloud", "deezer", "pandora",
            "tidal", "shazam", "podcast", "radio", "tunein", "bandcamp", "equalizer",
            "sound", "tune", "song", "track"
    };
    private static final String[] TRAVEL_KEYWORDS = {
            "travel", "trip", "hotel", "flight", "airline", "booking",
            "airbnb", "expedia", "kayak", "uber", "lyft", "taxi", "grab", "bolt",
            "vacation", "journey", "ticket"
    };
    private static final String[] NAVIGATION_KEYWORDS = {
            "nav", "map", "maps", "gps", "waze", "transit", "commute",
            "direction", "route", "compass", "speedometer", "location"
    };
    private static final String[] EDUCATION_KEYWORDS = {
            "edu", "learn", "school", "college", "course", "study",
            "duolingo", "khan", "coursera", "udemy", "quizlet", "dictionary", "translate",
            "math", "science", "academy", "lesson", "teach"
    };
    private static final String[] HEALTH_FITNESS_KEYWORDS = {
            "health", "fit", "fitness", "gym", "workout", "run", "running",
            "nike", "strava", "diet", "calorie", "step", "pedometer", "yoga", "sleep",
            "meditation", "headspace", "calm", "myfitnesspal", "garmin", "fitbit",
            "wellness", "heart", "pulse", "training"
    };
    private static final String[] PRODUCTIVITY_KEYWORDS = {
            "docs", "sheets", "slides", "word", "excel", "powerpoint",
            "office", "drive", "dropbox", "notion", "evernote", "keep", "trello", "asana",
            "todoist", "tasks", "calendar", "agenda", "scanner", "pdf", "acrobat",
            "work", "project", "kanban", "note", "notes", "memo"
    };
    private static final String[] UTILITIES_KEYWORDS = {
            "clock", "alarm", "timer", "stopwatch", "calculator", "weather",
            "flashlight", "files", "filemanager", "archive", "zip", "recorder", "voice",
            "utility", "calculator", "torch"
    };
    private static final String[] TOOLS_KEYWORDS = {
            "tool", "setting", "system", "security", "antivirus", "cleaner",
            "terminal", "termux", "benchmark", "speedtest", "cpu", "sensor", "wifi",
            "bluetooth", "network", "analyzer", "developer", "settings", "installer",
            "package", "admin", "debug"
    };
    private static final String[] NEWS_KEYWORDS = {
            "news", "bbc", "cnn", "reuters", "times", "journal", "daily",
            "paper", "press", "feed", "rss", "magazine", "medium", "flipboard", "article"
    };
    private static final String[] BOOKS_KEYWORDS = {
            "book", "reader", "kindle", "novel", "comic", "manga",
            "epub", "library", "audible", "wattpad", "webtoon", "story", "stories"
    };
    private static final String[] FOOD_KEYWORDS = {
            "food", "drink", "recipe", "cook", "cooking", "kitchen",
            "chef", "pizza", "burger", "coffee", "starbucks", "restaurant", "order",
            "delivery", "doordash", "ubereats", "grubhub", "zomato", "swiggy", "yelp",
            "cafe", "bake", "bakery", "dining", "menu"
    };
    private static final String[] LIFESTYLE_KEYWORDS = {
            "home", "house", "smart", "iot", "style", "fashion", "beauty",
            "makeup", "hair", "baby", "pet", "dog", "cat", "astro", "horoscope", "decor",
            "interior", "lifestyle", "garden", "plant"
    };

    private static AppCategory classifyByKeywords(String text) {
        if (containsAny(text, GAMES_KEYWORDS)) {
            return AppCategory.GAMES;
        }

        if (containsAny(text, COMMUNICATION_KEYWORDS)) {
            return AppCategory.COMMUNICATION;
        }

        if (containsAny(text, SOCIAL_KEYWORDS)) {
            return AppCategory.SOCIAL;
        }

        if (containsAny(text, FINANCE_KEYWORDS)) {
            return AppCategory.FINANCE;
        }

        if (containsAny(text, SHOPPING_KEYWORDS)) {
            return AppCategory.SHOPPING;
        }

        if (containsAny(text, ENTERTAINMENT_KEYWORDS)) {
            return AppCategory.ENTERTAINMENT;
        }

        if (containsAny(text, PHOTOGRAPHY_KEYWORDS)) {
            return AppCategory.PHOTOGRAPHY;
        }

        if (containsAny(text, VIDEO_KEYWORDS)) {
            return AppCategory.VIDEO;
        }

        if (containsAny(text, MUSIC_KEYWORDS)) {
            return AppCategory.MUSIC;
        }

        if (containsAny(text, TRAVEL_KEYWORDS)) {
            return AppCategory.TRAVEL;
        }

        if (containsAny(text, NAVIGATION_KEYWORDS)) {
            return AppCategory.NAVIGATION;
        }

        if (containsAny(text, EDUCATION_KEYWORDS)) {
            return AppCategory.EDUCATION;
        }

        if (containsAny(text, HEALTH_FITNESS_KEYWORDS)) {
            return AppCategory.HEALTH_FITNESS;
        }

        if (containsAny(text, PRODUCTIVITY_KEYWORDS)) {
            return AppCategory.PRODUCTIVITY;
        }

        if (containsAny(text, UTILITIES_KEYWORDS)) {
            return AppCategory.UTILITIES;
        }

        if (containsAny(text, TOOLS_KEYWORDS)) {
            return AppCategory.TOOLS;
        }

        if (containsAny(text, NEWS_KEYWORDS)) {
            return AppCategory.NEWS;
        }

        if (containsAny(text, BOOKS_KEYWORDS)) {
            return AppCategory.BOOKS;
        }

        if (containsAny(text, FOOD_KEYWORDS)) {
            return AppCategory.FOOD;
        }

        if (containsAny(text, LIFESTYLE_KEYWORDS)) {
            return AppCategory.LIFESTYLE;
        }

        return AppCategory.OTHER;
    }

    private static boolean containsAny(String text, String[] keywords) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}
