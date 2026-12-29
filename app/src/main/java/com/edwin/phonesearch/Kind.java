package com.edwin.phonesearch;

/** The kinds of result, in the order their cards are shown. */
enum Kind {
    APP("Apps"),
    SCREEN("Screens inside apps"),
    SHORTCUT("Long-press options"),
    SETTING("Phone settings"),
    CODE("Claude Code sessions"),
    CHAT("Claude and ChatGPT chats"),
    CODEX("Codex"),
    LINK("My links"),
    CONTACT("Contacts"),
    FILE("Files"),
    SUM("Sum"),
    WEB("Web");

    final String title;

    Kind(String title) {
        this.title = title;
    }

    /** These need a permission, so they stay off until the user turns them on. */
    boolean offAtFirst() {
        return this == CONTACT || this == FILE;
    }

    boolean isLink() {
        return this == CODE || this == CHAT || this == CODEX || this == LINK;
    }

    /** What can be a home screen icon, a favourite and a recent item. */
    boolean keeps() {
        return this != SUM && this != WEB;
    }
}
