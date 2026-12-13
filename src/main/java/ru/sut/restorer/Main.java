package ru.sut.restorer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

/**
 * Главный класс программы: консольное меню.
 * <p>
 * Программа определяет настоящий тип файла по его содержимому
 * и восстанавливает неверное или потерянное расширение.
 */
public class Main {

    private static final Logger log = LogManager.getLogger(Main.class);

    private final Scanner scanner = new Scanner(System.in);
    private final SignatureDatabase database;
    private final FileAnalyzer analyzer;

    /**
     * Создаёт программу с уже загруженной базой сигнатур.
     *
     * @param database база сигнатур
     */
    public Main(SignatureDatabase database) {
        this.database = database;
        this.analyzer = new FileAnalyzer(database);
    }

    /**
     * Точка входа: загружает базу и запускает меню.
     *
     * @param args не используются
     */
    public static void main(String[] args) {
        log.info("Программа запущена");
        SignatureDatabase database = new SignatureDatabase();
        try {
            database.loadDefault();
        } catch (IOException e) {
            System.out.println("Ошибка: " + e.getMessage());
            log.error("Не удалось загрузить базу сигнатур: {}", e.getMessage());
            return;
        }
        new Main(database).run();
        log.info("Программа завершена");
    }

    /**
     * Показывает меню и выполняет выбранные пункты, пока пользователь не выберет «Выход».
     */
    public void run() {
        System.out.println("=== Восстановление расширений файлов ===");
        System.out.println("В базе " + database.size() + " сигнатур форматов.");
        boolean working = true;
        while (working) {
            printMenu();
            String choice = readLine();
            if (choice == null) {
                break; // ввод закончился — выходим из программы
            }
            switch (choice) {
                case "1" -> checkFile();
                case "2" -> checkFolder();
                case "3" -> restoreFolder(false);
                case "4" -> restoreFolder(true);
                case "5" -> showDatabase();
                case "0" -> working = false;
                default -> System.out.println("Нет такого пункта. Введите число от 0 до 5.");
            }
        }
        System.out.println("До свидания!");
    }

    /**
     * Выводит пункты меню.
     */
    private void printMenu() {
        System.out.println();
        System.out.println("1. Проверить один файл");
        System.out.println("2. Проверить все файлы в папке");
        System.out.println("3. Исправить расширения в папке (переименовать файлы)");
        System.out.println("4. Исправить расширения в папке (сохранить копии в другую папку)");
        System.out.println("5. Показать базу сигнатур");
        System.out.println("0. Выход");
        System.out.print("Ваш выбор: ");
    }

    /**
     * Пункт 1: проверяет один файл и выводит результат.
     */
    private void checkFile() {
        File file = askPath("Введите путь к файлу: ");
        if (!file.isFile()) {
            System.out.println("Файл не найден: " + file);
            log.warn("Файл не найден: {}", file);
            return;
        }
        AnalysisResult result = analyzer.analyze(file);
        printTable(List.of(result));
    }

    /**
     * Пункт 2: проверяет все файлы в папке и выводит таблицу.
     */
    private void checkFolder() {
        List<AnalysisResult> results = analyzeFolder(askPath("Введите путь к папке: "));
        if (results != null) {
            printTable(results);
        }
    }

    /**
     * Пункты 3 и 4: проверяет папку и исправляет расширения.
     *
     * @param makeCopies {@code true} — сохранять копии в отдельную папку, {@code false} — переименовывать
     */
    private void restoreFolder(boolean makeCopies) {
        List<AnalysisResult> results = analyzeFolder(askPath("Введите путь к папке: "));
        if (results == null) {
            return;
        }
        File outputFolder = null;
        if (makeCopies) {
            outputFolder = askPath("Куда сохранить исправленные копии: ");
        }
        ExtensionRestorer restorer = new ExtensionRestorer(outputFolder);
        int fixed = 0;
        for (AnalysisResult result : results) {
            if (result.needsRestore()) {
                File newFile = restorer.restore(result);
                if (newFile != null) {
                    System.out.println(result.getFile().getName() + "  ->  " + newFile.getName());
                    fixed++;
                } else {
                    System.out.println(result.getFile().getName() + "  ->  ошибка, см. журнал logs/app.log");
                }
            }
        }
        System.out.println("Исправлено файлов: " + fixed);
    }

    /**
     * Пункт 5: выводит все сигнатуры из базы.
     */
    private void showDatabase() {
        System.out.printf("%-16s %-6s %-36s %s%n", "Расширения", "Смещ.", "Сигнатура", "Описание");
        for (Signature s : database.getSignatures()) {
            System.out.printf("%-16s %-6d %-36s %s%n", String.join(",", s.getExtensions()),
                    s.getOffset(), s.getHexString(), s.getDescription());
        }
        System.out.println("Всего сигнатур: " + database.size());
    }

    /**
     * Проверяет все файлы в папке (без вложенных папок).
     *
     * @param folder папка
     * @return список результатов или {@code null}, если папка не найдена или пуста
     */
    private List<AnalysisResult> analyzeFolder(File folder) {
        File[] files = folder.listFiles(File::isFile);
        if (files == null) {
            System.out.println("Папка не найдена: " + folder);
            log.warn("Папка не найдена: {}", folder);
            return null;
        }
        if (files.length == 0) {
            System.out.println("В папке нет файлов.");
            return null;
        }
        Arrays.sort(files);
        List<AnalysisResult> results = new ArrayList<>();
        for (File file : files) {
            results.add(analyzer.analyze(file));
        }
        log.info("Проверено файлов в папке {}: {}", folder, results.size());
        return results;
    }

    /**
     * Выводит результаты в виде таблицы и итог.
     *
     * @param results результаты анализа
     */
    private void printTable(List<AnalysisResult> results) {
        System.out.printf("%-22s %-6s %-6s %-20s %s%n", "Файл", "Сейчас", "Надо", "Статус", "Тип файла");
        for (AnalysisResult result : results) {
            System.out.println(result);
        }
        long needRestore = results.stream().filter(AnalysisResult::needsRestore).count();
        System.out.println("Всего файлов: " + results.size() + ", нужно исправить: " + needRestore);
    }

    /**
     * Спрашивает у пользователя путь. Кавычки по краям убираются — Windows добавляет их,
     * если перетащить файл в окно консоли.
     *
     * @param prompt текст вопроса
     * @return введённый путь
     */
    private File askPath(String prompt) {
        System.out.print(prompt);
        String path = readLine();
        if (path == null) {
            path = "";
        }
        path = path.replace("\"", "");
        return new File(path);
    }

    /**
     * Читает строку, которую ввёл пользователь.
     *
     * @return введённая строка без пробелов по краям или {@code null}, если ввод закончился
     *         (например, нажали Ctrl+Z) — так программа не падает с ошибкой
     */
    private String readLine() {
        if (!scanner.hasNextLine()) {
            return null;
        }
        return scanner.nextLine().trim();
    }
}
