package com.snjackson.callvars;

import org.junit.Test;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class WorkspaceBrowserTest {
    @Test public void classifiesFiles() {
        assertEquals(WorkspaceFiles.Kind.VIDEO, WorkspaceFiles.kind("studio/movie-1/final.mp4"));
        assertEquals(WorkspaceFiles.Kind.AUDIO, WorkspaceFiles.kind("studio/movie-1/media/vo-1.wav"));
        assertEquals(WorkspaceFiles.Kind.IMAGE, WorkspaceFiles.kind("pic.JPG"));
        assertEquals(WorkspaceFiles.Kind.TEXT, WorkspaceFiles.kind("capabilities_commercial_script.txt"));
        assertEquals(WorkspaceFiles.Kind.PROJECT, WorkspaceFiles.kind("studio/movie-1/project.json"));
    }

    @Test public void videosSortFirstAndSizesAreReadable() {
        List<WorkspaceFiles.Item> items = new ArrayList<>();
        items.add(new WorkspaceFiles.Item(new File("a.txt"), "a.txt", WorkspaceFiles.Kind.TEXT));
        items.add(new WorkspaceFiles.Item(new File("v.mp4"), "v.mp4", WorkspaceFiles.Kind.VIDEO));
        items.add(new WorkspaceFiles.Item(new File("s.wav"), "s.wav", WorkspaceFiles.Kind.AUDIO));
        WorkspaceFiles.sort(items);
        assertEquals("v.mp4", items.get(0).rel);
        assertEquals("s.wav", items.get(1).rel);
        assertEquals("4.85 MB", WorkspaceFiles.humanSize(5090702));
        assertEquals("512 B", WorkspaceFiles.humanSize(512));
    }

    @Test public void mimeTypesForShare() {
        assertEquals("video/mp4", WorkspaceFiles.mime("final.mp4"));
        assertEquals("audio/wav", WorkspaceFiles.mime("vo-1.wav"));
        assertEquals("text/plain", WorkspaceFiles.mime("script.txt"));
        assertEquals("image/png", WorkspaceFiles.mime("a.png"));
    }

    @Test public void textEditRoundTrip() throws Exception {
        File f = File.createTempFile("wspace", ".txt");
        WorkspaceFiles.writeText(f, "hello script");
        assertEquals("hello script", WorkspaceFiles.readText(f));
        WorkspaceFiles.writeText(f, "edited");
        assertEquals("edited", WorkspaceFiles.readText(f));
        f.delete();
    }

    @Test public void fileProviderCoversWorkspace() throws Exception {
        String xml = new String(Files.readAllBytes(new File("src/main/res/xml/file_paths.xml").toPath()), StandardCharsets.UTF_8);
        assertTrue(xml.contains("files-path") && xml.contains("workspace/"));
        assertTrue(xml.contains("files-path") && xml.contains("workspace/"));
    }

    @Test public void imageModelFallbackOrder() {
        assertArrayEquals(new String[]{"grok-2-image"}, AiClient.imageModels("https://api.x.ai/v1/images/generations"));
        assertArrayEquals(new String[]{"gpt-image-1", "dall-e-3", "dall-e-2"}, AiClient.imageModels("https://api.openai.com/v1/images/generations"));
        assertEquals("1024x1024", AiClient.dalleSize("dall-e-2", "1792x1024"));
    }
}
