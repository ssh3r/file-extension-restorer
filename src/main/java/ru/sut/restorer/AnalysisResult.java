package ru.sut.restorer;

import java.io.File;

/**
 * Результат анализа одного файла.
 */
public class AnalysisResult {

    private final File file;
    private final String currentExtension;
    private final String correctExtension;
    private final String description;
    private final FileStatus status;

    /**
     * Создаёт результат анализа.
     *
     * @param file             проверенный файл
     * @param currentExtension текущее расширение (пустая строка, если его нет)
     * @param correctExtension правильное расширение (пустая строка, если тип не определён)
     * @param description      описание типа файла или текст ошибки
     * @param status           статус проверки
     */
    public AnalysisResult(File file, String currentExtension, String correctExtension,
                          String description, FileStatus status) {
        this.file = file;
        this.currentExtension = currentExtension;
        this.correctExtension = correctExtension;
        this.description = description;
        this.status = status;
    }

    /**
     * Показывает, нужно ли исправлять расширение.
     *
     * @return {@code true}, если расширение неверное или его нет
     */
    public boolean needsRestore() {
        return status == FileStatus.WRONG || status == FileStatus.NO_EXTENSION;
    }

    /** @return проверенный файл */
    public File getFile() {
        return file;
    }

    /** @return текущее расширение */
    public String getCurrentExtension() {
        return currentExtension;
    }

    /** @return правильное расширение */
    public String getCorrectExtension() {
        return correctExtension;
    }

    /** @return описание типа файла */
    public String getDescription() {
        return description;
    }

    /** @return статус проверки */
    public FileStatus getStatus() {
        return status;
    }

    /**
     * Возвращает результат одной строкой для вывода в таблицу.
     *
     * @return строка с именем файла, расширениями, статусом и описанием
     */
    @Override
    public String toString() {
        return String.format("%-22s %-6s %-6s %-20s %s", file.getName(), currentExtension,
                correctExtension, status.getText(), description);
    }
}
