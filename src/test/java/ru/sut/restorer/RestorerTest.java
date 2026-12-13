package ru.sut.restorer;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Модульные тесты основных методов программы.
 */
public class RestorerTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    private static final byte[] PDF = "%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII);

    /** Временная папка, которая удаляется после каждого теста. */
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private SignatureDatabase database;
    private FileAnalyzer analyzer;

    @Before
    public void setUp() throws IOException {
        database = new SignatureDatabase();
        database.loadDefault();
        analyzer = new FileAnalyzer(database);
    }

    /** Создаёт во временной папке файл с заданным содержимым. */
    private File createFile(String name, byte[] content) throws IOException {
        File file = new File(tmp.getRoot(), name);
        Files.write(file.toPath(), content);
        return file;
    }

    // ---------- Signature ----------

    @Test
    public void parseHexReadsBytesAndWildcards() {
        int[] bytes = Signature.parseHex("89 50 ?? 47");
        assertEquals(0x89, bytes[0]);
        assertEquals(Signature.ANY_BYTE, bytes[2]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void parseRejectsWrongLine() {
        Signature.parse("png;только два поля");
    }

    @Test(expected = IllegalArgumentException.class)
    public void parseRejectsWrongHex() {
        Signature.parse("png;PNG;0;ZZ 50");
    }

    @Test
    public void signatureWithOffset() {
        Signature tar = Signature.parse("tar;TAR archive;257;75 73 74 61 72");
        byte[] header = new byte[300];
        System.arraycopy("ustar".getBytes(StandardCharsets.US_ASCII), 0, header, 257, 5);
        assertTrue(tar.matches(header, header.length));
        assertFalse(tar.matches(header, 100)); // файл короче сигнатуры
    }

    // ---------- SignatureDatabase ----------

    @Test
    public void databaseIsLoaded() {
        assertTrue(database.size() > 50);
    }

    @Test
    public void badLinesAreSkipped() throws IOException {
        String text = "# комментарий\npng;PNG;0;89 50 4E 47\nплохая строка\ngif;GIF;abc;47 49\n";
        SignatureDatabase small = new SignatureDatabase();
        small.load(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1, small.size());
    }

    @Test(expected = IOException.class)
    public void emptyDatabaseIsError() throws IOException {
        new SignatureDatabase().load(new ByteArrayInputStream("# пусто\n".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void longestSignatureWins() {
        // фото Canon CR2 начинается так же, как TIFF, но его сигнатура длиннее
        byte[] cr2 = {0x49, 0x49, 0x2A, 0x00, 0x10, 0x00, 0x00, 0x00, 0x43, 0x52, 0, 0};
        assertEquals("cr2", database.findBest(cr2, cr2.length).getMainExtension());
    }

    // ---------- FileAnalyzer ----------

    @Test
    public void correctExtension() throws IOException {
        AnalysisResult r = analyzer.analyze(createFile("picture.png", PNG));
        assertEquals(FileStatus.OK, r.getStatus());
    }

    @Test
    public void wrongExtension() throws IOException {
        AnalysisResult r = analyzer.analyze(createFile("document.txt", PDF));
        assertEquals(FileStatus.WRONG, r.getStatus());
        assertEquals("pdf", r.getCorrectExtension());
    }

    @Test
    public void noExtension() throws IOException {
        AnalysisResult r = analyzer.analyze(createFile("picture", PNG));
        assertEquals(FileStatus.NO_EXTENSION, r.getStatus());
        assertEquals("png", r.getCorrectExtension());
    }

    @Test
    public void docxInsideZip() throws IOException {
        File file = new File(tmp.getRoot(), "report");
        try (ZipOutputStream zip = new ZipOutputStream(new java.io.FileOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write("<document/>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertEquals("docx", analyzer.analyze(file).getCorrectExtension());
    }

    @Test
    public void textFiles() throws IOException {
        assertEquals("json", analyzer.analyze(createFile("data", "{\"a\": 1}".getBytes(StandardCharsets.UTF_8)))
                .getCorrectExtension());
        AnalysisResult java = analyzer.analyze(createFile("Main.java", "public class Main {}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(FileStatus.OK, java.getStatus());
    }

    @Test
    public void unknownEmptyAndMissingFiles() throws IOException {
        assertEquals(FileStatus.UNKNOWN, analyzer.analyze(createFile("x.bin", new byte[]{0x13, 0, 0x7F, 0})).getStatus());
        assertEquals(FileStatus.ERROR, analyzer.analyze(createFile("empty.png", new byte[0])).getStatus());
        assertEquals(FileStatus.ERROR, analyzer.analyze(new File(tmp.getRoot(), "nothing.png")).getStatus());
    }

    @Test
    public void extensionFromName() {
        assertEquals("png", FileAnalyzer.getExtension("Photo.PNG"));
        assertEquals("", FileAnalyzer.getExtension("README"));
        assertEquals("", FileAnalyzer.getExtension(".gitignore"));
    }

    // ---------- ExtensionRestorer ----------

    @Test
    public void makeNewName() {
        assertEquals("photo.png", ExtensionRestorer.makeNewName("photo.txt", "txt", "png"));
        assertEquals("photo.png", ExtensionRestorer.makeNewName("photo", "", "png"));
    }

    @Test
    public void renameFile() throws IOException {
        File file = createFile("scan.txt", PDF);
        File result = new ExtensionRestorer(null).restore(analyzer.analyze(file));
        assertNotNull(result);
        assertEquals("scan.pdf", result.getName());
        assertFalse(file.exists());
    }

    @Test
    public void copyKeepsOriginal() throws IOException {
        File file = createFile("scan", PDF);
        File out = new File(tmp.getRoot(), "out");
        File result = new ExtensionRestorer(out).restore(analyzer.analyze(file));
        assertTrue(result.exists());
        assertTrue(file.exists());
    }

    @Test
    public void existingFileIsNotOverwritten() throws IOException {
        createFile("scan.pdf", PDF);
        File result = new ExtensionRestorer(null).restore(analyzer.analyze(createFile("scan", PDF)));
        assertEquals("scan(1).pdf", result.getName());
    }

    @Test
    public void correctFileIsNotChanged() throws IOException {
        File file = createFile("ok.pdf", PDF);
        assertNull(new ExtensionRestorer(null).restore(analyzer.analyze(file)));
        assertTrue(file.exists());
    }
}
