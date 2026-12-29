package com.edwin.phonesearch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class LinksTest {
    private static final String UUID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    private Links links;

    @Before
    public void start() {
        links = new Links(RuntimeEnvironment.getApplication());
    }

    @Test
    public void eachLinkGoesToItsCard() {
        assertEquals(Kind.CODE, Links.kind("https://claude.ai/code/session_abc"));
        assertEquals(Kind.CHAT, Links.kind("https://claude.ai/chat/" + UUID));
        assertEquals(Kind.CHAT, Links.kind("https://chatgpt.com/c/" + UUID));
        assertEquals(Kind.CODEX, Links.kind("https://chatgpt.com/codex/tasks/task_1"));
        assertEquals(Kind.LINK, Links.kind("https://claude.ai/messages/abc"));
        assertEquals(Kind.LINK, Links.kind("https://claude.ai.example.com/code/x"));
        assertEquals(Kind.LINK, Links.kind("https://example.com/code/"));
    }

    @Test
    public void aPastedListIsRead() {
        List<Links.Link> l = Links.parse("# Work\nBuild box | https://claude.ai/code/session_1\n\nno link here\n# Home\nhttps://www.example.com/a\nNotes: https://example.com/b.\nhttp://plain.example/c");
        assertEquals(3, l.size());
        assertEquals("Build box", l.get(0).name);
        assertEquals("Work", l.get(0).group);
        assertEquals("example.com/a", l.get(1).name);
        assertEquals("Home", l.get(1).group);
        assertEquals("Notes", l.get(2).name);
        assertEquals("https://example.com/b", l.get(2).url);
    }

    @Test
    public void addingAgainRenamesAndRemovingRemoves() {
        links.add(Links.parse("A | https://example.com/1\nB | https://example.com/2"));
        links.add(Links.parse("A new | https://example.com/1"));
        assertEquals(2, links.own().size());
        assertEquals("A new", links.own().get(0).name);
        assertTrue(links.isOwn("https://example.com/1"));
        links.remove("https://example.com/1");
        assertEquals(1, links.own().size());
    }

    @Test
    public void sharedTextGivesALinkAndAName() {
        assertEquals("https://claude.ai/code/session_1", Links.address("Look: https://claude.ai/code/session_1."));
        assertNull(Links.address("nothing"));
        assertEquals("Look", AddLinkActivity.suggest(null, "Look: https://claude.ai/code/session_1", "https://claude.ai/code/session_1"));
        assertEquals("Subject", AddLinkActivity.suggest("Subject", "x https://a.b/c", "https://a.b/c"));
    }

    private static ByteArrayInputStream zip(String... namesAndTexts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (int i = 0; i < namesAndTexts.length; i += 2) {
                z.putNextEntry(new ZipEntry(namesAndTexts[i]));
                z.write(namesAndTexts[i + 1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return new ByteArrayInputStream(out.toByteArray());
    }

    @Test
    public void exportsGiveChatNames() throws IOException {
        String claude = "[{\"uuid\":\"" + UUID + "\",\"name\":\"Trip plan\",\"account\":{\"uuid\":\"zz\"},\"chat_messages\":[{\"uuid\":\"m\",\"text\":\"hi\"}]},{\"uuid\":\"" + UUID + "x\",\"name\":\"\"}]";
        assertEquals(1, links.importExport(zip("users.json", "[{\"uuid\":\"u1234567890\",\"name\":\"Me\"}]", "conversations.json", claude)));
        String gpt = "[{\"title\":\"Recipe\",\"create_time\":1.5,\"mapping\":{\"a\":{\"id\":\"a\",\"message\":null}},\"conversation_id\":\"abcdef12-3456\",\"id\":\"abcdef12-3456\"}]";
        assertEquals(2, links.importExport(zip("x/conversations-000.json", gpt, "x/conversations-001.json", gpt.replace("abcdef12", "bbbdef12").replace("Recipe", "Second"))));
        assertEquals(3, links.imported().size());
        assertEquals(2, links.importExport(zip("x/conversations-000.json", gpt, "x/conversations-001.json", gpt.replace("abcdef12", "bbbdef12"))));
        assertEquals(3, links.imported().size());
        assertEquals(1, links.importExport(new ByteArrayInputStream(claude.getBytes(StandardCharsets.UTF_8))));
        boolean found = false;
        for (Item i : links.items()) if (i.data.equals("https://claude.ai/chat/" + UUID)) found = i.kind == Kind.CHAT && i.title.equals("Trip plan") && i.sub.equals("Claude chat");
        assertTrue(found);
        links.clearImported();
        assertEquals(0, links.imported().size());
    }

    @Test
    public void otherFilesAreRefusedAndChangeNothing() throws IOException {
        assertEquals(0, links.importExport(zip("a.txt", "x")));
        assertEquals(0, links.importExport(new ByteArrayInputStream("{\"a\":1}".getBytes(StandardCharsets.UTF_8))));
        assertThrows(IOException.class, () -> links.importExport(new ByteArrayInputStream("not json at all".getBytes(StandardCharsets.UTF_8))));
        assertThrows(IOException.class, () -> links.importExport(new ByteArrayInputStream("[{\"uuid\":".getBytes(StandardCharsets.UTF_8))));
    }
}
