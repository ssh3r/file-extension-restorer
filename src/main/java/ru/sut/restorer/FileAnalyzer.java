package ru.sut.restorer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipFile;

/**
 * Определяет настоящий тип файла по его содержимому.
 * <p>
 * Порядок проверки:
 * <ol>
 *     <li>читаем начало файла;</li>
 *     <li>ищем подходящую сигнатуру в базе;</li>
 *     <li>если это ZIP-архив — смотрим внутрь: это может быть docx, xlsx, pptx или jar;</li>
 *     <li>если сигнатуры нет — проверяем, не текстовый ли это файл;</li>
 *     <li>сравниваем найденный тип с текущим расширением.</li>
 * </ol>
 */
public class FileAnalyzer {

    private static final Logger log = LogManager.getLogger(FileAnalyzer.class);

    /** Расширения, которые подходят для любого текстового файла. */
    private static final String[] TEXT_EXTENSIONS = {"txt", "md", "log", "csv", "ini", "json", "html",
            "htm", "xml", "java", "py", "c", "cpp", "js", "css", "sql", "bat"};

    private final SignatureDatabase database;
    private final int headerSize;

    /**
     * Создаёт анализатор.
     *
     * @param database база сигнатур
     */
    public FileAnalyzer(SignatureDatabase database) {
        this.database = database;
        // читаем столько байтов, сколько нужно самой «дальней» сигнатуре, но не меньше 1 КБ
        this.headerSize = Math.max(1024, database.getMaxLength());
    }

    /**
     * Анализирует один файл.
     *
     * @param file файл
     * @return результат анализа (при ошибке — со статусом {@link FileStatus#ERROR})
     */
    public AnalysisResult analyze(File file) {
        String extension = getExtension(file.getName());
        if (!file.isFile()) {
            return new AnalysisResult(file, extension, "", "Файл не найден", FileStatus.ERROR);
        }
        if (file.length() == 0) {
            return new AnalysisResult(file, extension, "", "Пустой файл", FileStatus.ERROR);
        }
        byte[] header = new byte[headerSize];
        int length;
        try {
            length = readHeader(file, header);
        } catch (IOException e) {
            log.error("Ошибка чтения файла {}: {}", file, e.getMessage());
            return new AnalysisResult(file, extension, "", "Ошибка чтения файла", FileStatus.ERROR);
        }
        AnalysisResult result = detectType(file, extension, header, length);
        log.debug("{} -> {} ({})", file.getName(), result.getCorrectExtension(), result.getStatus());
        return result;
    }

    /**
     * Определяет тип файла по прочитанному заголовку.
     *
     * @param file      файл
     * @param extension текущее расширение
     * @param header    первые байты файла
     * @param length    сколько байтов прочитано
     * @return результат анализа
     */
    private AnalysisResult detectType(File file, String extension, byte[] header, int length) {
        Signature signature = database.findBest(header, length);
        if (signature != null && signature.getMainExtension().equals("zip")) {
            String zipType = checkZip(file);
            if (zipType != null) {
                FileStatus status = compare(extension, zipType.equals(extension));
                return new AnalysisResult(file, extension, zipType, describeZip(zipType), status);
            }
        }
        if (signature != null) {
            FileStatus status = compare(extension, signature.hasExtension(extension));
            return new AnalysisResult(file, extension, signature.getMainExtension(),
                    signature.getDescription(), status);
        }
        if (isText(header, length)) {
            FileStatus status = compare(extension, isTextExtension(extension));
            return new AnalysisResult(file, extension, detectTextType(header, length), "Текстовый файл", status);
        }
        return new AnalysisResult(file, extension, "", "Неизвестный формат", FileStatus.UNKNOWN);
    }

    /**
     * Выбирает статус по текущему расширению.
     *
     * @param extension  текущее расширение
     * @param isAccepted подходит ли это расширение к найденному типу
     * @return статус
     */
    private FileStatus compare(String extension, boolean isAccepted) {
        if (extension.isEmpty()) {
            return FileStatus.NO_EXTENSION;
        }
        return isAccepted ? FileStatus.OK : FileStatus.WRONG;
    }

    /**
     * Читает начало файла в массив.
     *
     * @param file   файл
     * @param header массив, куда читать
     * @return сколько байтов прочитано
     * @throws IOException если файл не читается
     */
    private int readHeader(File file, byte[] header) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return in.readNBytes(header, 0, header.length);
        }
    }

    /**
     * Смотрит внутрь ZIP-архива: документы Word, Excel, PowerPoint и программы Java
     * тоже являются ZIP-архивами и отличаются только файлами внутри.
     *
     * @param file ZIP-файл
     * @return "docx", "xlsx", "pptx", "jar" или {@code null}, если это обычный архив
     */
    private String checkZip(File file) {
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("word/document.xml") != null) {
                return "docx";
            }
            if (zip.getEntry("xl/workbook.xml") != null) {
                return "xlsx";
            }
            if (zip.getEntry("ppt/presentation.xml") != null) {
                return "pptx";
            }
            if (zip.getEntry("META-INF/MANIFEST.MF") != null) {
                return "jar";
            }
        } catch (IOException e) {
            log.debug("Не удалось открыть архив {}: {}", file.getName(), e.getMessage());
        }
        return null;
    }

    /**
     * Возвращает описание для формата, найденного внутри ZIP-архива.
     *
     * @param type расширение формата
     * @return описание
     */
    private String describeZip(String type) {
        switch (type) {
            case "docx":
                return "Документ Word";
            case "xlsx":
                return "Таблица Excel";
            case "pptx":
                return "Презентация PowerPoint";
            default:
                return "Программа Java (JAR)";
        }
    }

    /**
     * Проверяет, похоже ли содержимое на текст: в тексте не бывает нулевых байтов.
     *
     * @param header первые байты файла
     * @param length сколько байтов прочитано
     * @return {@code true}, если нулевых байтов нет
     */
    static boolean isText(byte[] header, int length) {
        for (int i = 0; i < length; i++) {
            if (header[i] == 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Определяет вид текстового файла по первым символам.
     *
     * @param header первые байты файла
     * @param length сколько байтов прочитано
     * @return "json", "html" или "txt"
     */
    static String detectTextType(byte[] header, int length) {
        String start = new String(header, 0, Math.min(length, 100)).trim().toLowerCase();
        if (start.startsWith("{") || start.startsWith("[")) {
            return "json";
        }
        if (start.startsWith("<!doctype html") || start.startsWith("<html")) {
            return "html";
        }
        return "txt";
    }

    /**
     * Проверяет, является ли расширение «текстовым».
     *
     * @param extension расширение
     * @return {@code true}, если оно есть в списке текстовых расширений
     */
    static boolean isTextExtension(String extension) {
        for (String ext : TEXT_EXTENSIONS) {
            if (ext.equals(extension)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Возвращает расширение из имени файла (маленькими буквами, без точки).
     *
     * @param fileName имя файла
     * @return расширение или пустая строка, если его нет
     */
    public static String getExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase();
    }
}
