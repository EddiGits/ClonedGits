package com.edwin.phonesearch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What is found, on which card, and in which order. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class SearchTest {
    private final Map<Kind, List<Entry>> lists = new EnumMap<>(Kind.class);
    private final Map<String, Integer> opened = new HashMap<>();
    private Set<Kind> on = EnumSet.allOf(Kind.class);

    private Item put(Kind k, String title, String sub, String words) {
        Item i = new Item(k, title, sub, "pkg." + title.hashCode(), title, title, "", words);
        lists.computeIfAbsent(k, x -> new ArrayList<>()).add(new Entry(i));
        return i;
    }

    private Map<Kind, List<Item>> find(String typed) {
        return Search.find(lists, on, opened, typed);
    }

    private String titles(Kind k, String typed) {
        StringBuilder b = new StringBuilder();
        for (Item i : find(typed).getOrDefault(k, Collections.emptyList())) b.append(b.length() == 0 ? "" : ", ").append(i.title);
        return b.toString();
    }

    private void phone() {
        put(Kind.APP, "WhatsApp", "", "");
        put(Kind.APP, "WhatsApp Business", "", "");
        put(Kind.APP, "Messages", "", "");
        put(Kind.APP, "Claude", "", "");
        put(Kind.APP, "YouTube", "", "");
        put(Kind.APP, "Settings", "", "");
        put(Kind.APP, "Camera", "", "");
        put(Kind.SCREEN, "Camera", "WhatsApp", "");
        put(Kind.SCREEN, "Contact Picker", "WhatsApp", "");
        put(Kind.SCREEN, "Mode Switch", "Camera", "");
        put(Kind.SHORTCUT, "Code", "Claude", "");
        put(Kind.SHORTCUT, "Start voice", "Claude", "");
        put(Kind.SHORTCUT, "New conversation", "Messages", "");
        put(Kind.SETTING, "Wireless debugging", "Developer options", "adb over wifi pair developer options");
        put(Kind.SETTING, "Wi-Fi", "", "wifi wireless internet");
        put(Kind.SETTING, "Wi\u2011Fi calling", "", "vowifi");
        put(Kind.SETTING, "Dark theme", "", "dark mode night");
        put(Kind.CONTACT, "Cody", "+1 555 · Mobile", "1555");
    }

    @Test
    public void cardsComeInHisOrderAndEmptyOnesStayAway() {
        phone();
        assertEquals("[APP, SCREEN]", find("whatsapp").keySet().toString());
        assertEquals("[APP, SHORTCUT]", find("claude").keySet().toString());
        assertEquals("[APP, SCREEN]", find("camera").keySet().toString());
        assertTrue(find("").isEmpty());
        assertTrue(find("  !? ").isEmpty());
        assertTrue(find("zzzzqqq").isEmpty());
    }

    @Test
    public void longPressOptionsAreFoundByTheirOwnNameAndTheirAppsName() {
        phone();
        assertEquals("Code", titles(Kind.SHORTCUT, "claude code"));
        assertEquals("Start voice", titles(Kind.SHORTCUT, "claude voice"));
        assertEquals("New conversation", titles(Kind.SHORTCUT, "new conv"));
        assertEquals("New conversation", titles(Kind.SHORTCUT, "messages new"));
        assertEquals("Code, Start voice", titles(Kind.SHORTCUT, "claude"));
    }

    @Test
    public void bestMatchComesFirst() {
        phone();
        assertEquals("WhatsApp, WhatsApp Business", titles(Kind.APP, "wha"));
        assertEquals("Camera, Contact Picker", titles(Kind.SCREEN, "whatsapp"));
        assertEquals("Wi-Fi", find("wifi").get(Kind.SETTING).get(0).title);
        assertEquals("Wi-Fi", find("wi-fi").get(Kind.SETTING).get(0).title);
        assertEquals("Wi-Fi", find("Wi fi").get(Kind.SETTING).get(0).title);
    }

    @Test
    public void settingsAreFoundByOtherWordsForThem() {
        phone();
        assertEquals("Wireless debugging", titles(Kind.SETTING, "wireless deb"));
        assertEquals("Wireless debugging", titles(Kind.SETTING, "adb"));
        assertEquals("Dark theme", titles(Kind.SETTING, "dark mode"));
    }

    @Test
    public void typingSlipsAreForgivenOnlyWhenNothingFitsPlainly() {
        phone();
        assertEquals("WhatsApp, WhatsApp Business", titles(Kind.APP, "whatsaap"));
        assertEquals("WhatsApp, WhatsApp Business", titles(Kind.APP, "watsapp"));
        assertEquals("WhatsApp, WhatsApp Business", titles(Kind.APP, "hwatsapp"));
        assertEquals("Wireless debugging", titles(Kind.SETTING, "wirless debuging"));
        assertEquals("YouTube", titles(Kind.APP, "youtbe"));
        assertEquals("YouTube", titles(Kind.APP, "yt"));
        // "code" is a real result, so "Cody" and "Mode Switch" stay away.
        assertEquals("[SHORTCUT]", find("code").keySet().toString());
    }

    @Test
    public void cardsThatAreOffAreNotSearched() {
        phone();
        on = EnumSet.of(Kind.APP);
        assertEquals("[APP]", find("whatsapp").keySet().toString());
        assertTrue(find("2+2").isEmpty());
    }

    @Test
    public void whatIsOpenedOftenMovesUp() {
        Item first = put(Kind.APP, "Notes", "", "");
        Item second = put(Kind.APP, "Notion", "", "");
        assertEquals("Notes, Notion", titles(Kind.APP, "not"));
        opened.put(second.key(), 5);
        assertEquals("Notion, Notes", titles(Kind.APP, "not"));
        assertEquals("Notes, Notion", titles(Kind.APP, "notes") + ", Notion");
        assertFalse(first.key().equals(second.key()));
    }

    @Test
    public void tamilNamesWork() {
        put(Kind.CONTACT, "அம்மா வீடு", "", "");
        put(Kind.CONTACT, "அண்ணா", "", "");
        assertEquals("அம்மா வீடு", titles(Kind.CONTACT, "அம்மா"));
        assertEquals("அம்மா வீடு", titles(Kind.CONTACT, "வீடு"));
        assertEquals("José", put(Kind.CONTACT, "José", "", "").title);
        assertEquals("José", titles(Kind.CONTACT, "jose"));
    }

    @Test
    public void aBigPhoneIsSearchedQuickly() {
        for (int i = 0; i < 12000; i++) put(Kind.SCREEN, "Some Screen Number " + i, "App " + i % 300 + " · Some Screen", "");
        find("warm up");
        long t = System.nanoTime();
        for (String s : new String[]{"s", "scre", "screen 77", "xqzwvk", "nummber 9"}) {
            Map<Kind, List<Item>> m = find(s);
            for (List<Item> l : m.values()) assertTrue(l.size() <= Search.MOST);
        }
        long each = (System.nanoTime() - t) / 5_000_000;
        System.out.println("12,000 screens: " + each + " ms a search");
        assertTrue(each + " ms", each < 400);
    }

    @Test
    public void classNamesBecomeReadable() {
        assertEquals("Wifi Settings", Text.fromClass("com.android.settings.Settings$WifiSettingsActivity"));
        assertEquals("HTML Page 2", Text.fromClass("a.b.HTMLPage2"));
        assertEquals("Activity", Text.fromClass("a.b.Activity"));
        assertEquals("Share target", Text.fromClass("a.b.share_target"));
    }

    @Test
    public void sums() {
        assertEquals("100", Sum.solve("25*4"));
        assertEquals("100", Sum.solve("25 x 4 ="));
        assertEquals("0.3", Sum.solve("0.1+0.2"));
        assertEquals("516.666666667", Sum.solve("(1,200+350)/3"));
        assertEquals("449.82", Sum.solve("18% of 2499"));
        assertEquals("550", Sum.solve("500+10%"));
        assertEquals("450", Sum.solve("500 - 10%"));
        assertEquals("1024", Sum.solve("2^10"));
        assertEquals("12", Sum.solve("sqrt(144)"));
        assertEquals("-6", Sum.solve("-2*3"));
        assertEquals("100000", Sum.solve("99999+1"));
        for (String s : new String[]{"", "42", "10%", "-5", "2+", "(2+3", "1/0", "max", "x", "claude", "wifi 6", "1.2.3+1", "2 2+1", "+", "sqrt"}) {
            assertNull(s, Sum.solve(s));
        }
    }
}
