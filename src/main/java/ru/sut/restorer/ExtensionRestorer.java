package ru.sut.restorer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Исправляет расширения файлов.
 * <p>
 * Работает в двух режимах: переименовывает сам файл или делает копию
 * с правильным именем в другой папке (оригинал не меняется).
 * Существующие файлы никогда не перезаписываются.
 */
public class ExtensionRestorer {

    private static final Logger log = LogManager.getLogger(ExtensionRestorer.class);

    private final File outputFolder;

    /**
     * Создаёт объект для исправления расширений.
     *
     * @param outputFolder папка для копий; {@code null} — переименовывать файлы на месте
     */
    public ExtensionRestorer(File outputFolder) {
        this.outputFolder = outputFolder;
    }

    /**
     * Исправляет расширение одного файла.
     *
     * @param result результат анализа файла
     * @return новый файл или {@code null}, если исправлять не нужно или произошла ошибка
     */
    public File restore(AnalysisResult result) {
        if (!result.needsRestore()) {
            return null;
        }
        File source = result.getFile();
        String newName = makeNewName(source.getName(), result.getCurrentExtension(), result.getCorrectExtension());
        File folder = (outputFolder != null) ? outputFolder : source.getAbsoluteFile().getParentFile();
        File target = findFreeName(folder, newName);
        try {
            if (outputFolder != null) {
                Files.createDirectories(outputFolder.toPath());
                Files.copy(source.toPath(), target.toPath());
            } else {
                Files.move(source.toPath(), target.toPath());
            }
            log.info("{} -> {}", source.getName(), target.getName());
            return target;
        } catch (IOException e) {
            log.error("Не удалось исправить {}: {}", source.getName(), e.getMessage());
            return null;
        }
    }

    /**
     * Составляет новое имя файла: неверное расширение заменяется, отсутствующее — добавляется.
     *
     * @param fileName     текущее имя файла
     * @param oldExtension текущее расширение (может быть пустым)
     * @param newExtension правильное расширение
     * @return новое имя, например {@code "photo.png"}
     */
    public static String makeNewName(String fileName, String oldExtension, String newExtension) {
        String baseName = fileName;
        if (!oldExtension.isEmpty()) {
            baseName = fileName.substring(0, fileName.length() - oldExtension.length() - 1);
        }
        return baseName + "." + newExtension;
    }

    /**
     * Подбирает свободное имя: если файл с таким именем уже есть, добавляет номер —
     * {@code photo(1).png}, {@code photo(2).png} и так далее.
     *
     * @param folder папка
     * @param name   желаемое имя
     * @return файл с именем, которое ещё не занято
     */
    public static File findFreeName(File folder, String name) {
        File file = new File(folder, name);
        int dot = name.lastIndexOf('.');
        String base = name.substring(0, dot);
        String ext = name.substring(dot);
        int number = 1;
        while (file.exists()) {
            file = new File(folder, base + "(" + number + ")" + ext);
            number++;
        }
        return file;
    }
}
