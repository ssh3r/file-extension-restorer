package ru.sut.restorer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * База сигнатур форматов файлов.
 * <p>
 * Загружается из файла {@code signatures.csv}, который лежит внутри программы.
 * Каждая строка файла — одна сигнатура. Строки с ошибками пропускаются.
 */
public class SignatureDatabase {

    private static final Logger log = LogManager.getLogger(SignatureDatabase.class);

    private final List<Signature> signatures = new ArrayList<>();

    /**
     * Загружает встроенную базу сигнатур.
     *
     * @throws IOException если файл базы не найден или пустой
     */
    public void loadDefault() throws IOException {
        InputStream in = SignatureDatabase.class.getResourceAsStream("/signatures.csv");
        if (in == null) {
            throw new IOException("Не найден файл базы signatures.csv");
        }
        load(in);
    }

    /**
     * Загружает сигнатуры из потока.
     *
     * @param in поток с текстом базы
     * @throws IOException если в базе нет ни одной правильной строки
     */
    public void load(InputStream in) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                addLine(line, lineNumber);
            }
        }
        if (signatures.isEmpty()) {
            throw new IOException("В базе сигнатур нет ни одной правильной строки");
        }
        log.info("Загружено сигнатур: {}", signatures.size());
    }

    /**
     * Разбирает одну строку базы и добавляет сигнатуру в список.
     * Пустые строки и комментарии (начинаются с #) пропускаются.
     *
     * @param line       строка
     * @param lineNumber номер строки (для сообщения об ошибке)
     */
    private void addLine(String line, int lineNumber) {
        if (line.isBlank() || line.startsWith("#")) {
            return;
        }
        try {
            signatures.add(Signature.parse(line));
        } catch (IllegalArgumentException e) {
            log.warn("Строка {} базы пропущена: {}", lineNumber, e.getMessage());
        }
    }

    /**
     * Ищет сигнатуру, подходящую к началу файла.
     * Если подходят несколько, выбирается самая длинная — она самая точная.
     *
     * @param header первые байты файла
     * @param length сколько байтов прочитано
     * @return найденная сигнатура или {@code null}, если ничего не подошло
     */
    public Signature findBest(byte[] header, int length) {
        Signature best = null;
        for (Signature s : signatures) {
            if (s.matches(header, length) && (best == null || s.getLength() > best.getLength())) {
                best = s;
            }
        }
        return best;
    }

    /**
     * Считает, сколько байтов нужно прочитать из файла, чтобы проверить все сигнатуры.
     *
     * @return максимальное значение «смещение + длина» среди всех сигнатур
     */
    public int getMaxLength() {
        return signatures.stream()
                .mapToInt(s -> s.getOffset() + s.getLength())
                .max()
                .orElse(0);
    }

    /** @return список всех сигнатур */
    public List<Signature> getSignatures() {
        return signatures;
    }

    /** @return количество сигнатур в базе */
    public int size() {
        return signatures.size();
    }
}
