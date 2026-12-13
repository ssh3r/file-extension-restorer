package ru.sut.restorer;

/**
 * Сигнатура («магическое число») одного формата файла.
 * <p>
 * Хранит байты, с которых начинается файл этого формата, смещение этих байтов
 * от начала файла и список подходящих расширений.
 */
public class Signature {

    /** Значение в массиве байтов, которое означает «здесь может быть любой байт». */
    public static final int ANY_BYTE = -1;

    private final String[] extensions;
    private final String description;
    private final int offset;
    private final int[] bytes;

    /**
     * Создаёт сигнатуру.
     *
     * @param extensions  допустимые расширения (первое — основное)
     * @param description описание формата
     * @param offset      смещение сигнатуры от начала файла в байтах
     * @param bytes       байты сигнатуры (значение {@link #ANY_BYTE} — любой байт)
     */
    public Signature(String[] extensions, String description, int offset, int[] bytes) {
        this.extensions = extensions;
        this.description = description;
        this.offset = offset;
        this.bytes = bytes;
    }

    /**
     * Создаёт сигнатуру из строки базы вида {@code "png;PNG image;0;89 50 4E 47"}.
     *
     * @param line строка из файла базы
     * @return сигнатура
     * @throws IllegalArgumentException если строка записана неправильно
     */
    public static Signature parse(String line) {
        String[] parts = line.split(";");
        if (parts.length != 4) {
            throw new IllegalArgumentException("нужно 4 поля через «;», а найдено " + parts.length);
        }
        String[] extensions = parts[0].trim().split(",");
        String description = parts[1].trim();
        int offset;
        try {
            offset = Integer.parseInt(parts[2].trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("смещение должно быть числом: " + parts[2]);
        }
        int[] bytes = parseHex(parts[3].trim());
        return new Signature(extensions, description, offset, bytes);
    }

    /**
     * Переводит строку вида {@code "89 50 ?? 47"} в массив чисел.
     *
     * @param hex байты в шестнадцатеричном виде через пробел
     * @return массив байтов (от 0 до 255, или {@link #ANY_BYTE} для «??»)
     * @throws IllegalArgumentException если встретился неправильный байт
     */
    public static int[] parseHex(String hex) {
        String[] items = hex.split(" ");
        int[] result = new int[items.length];
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals("??")) {
                result[i] = ANY_BYTE;
            } else {
                try {
                    result[i] = Integer.parseInt(items[i], 16);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("неправильный байт «" + items[i] + "»");
                }
            }
        }
        return result;
    }

    /**
     * Проверяет, совпадает ли сигнатура с началом файла.
     *
     * @param header первые байты файла
     * @param length сколько байтов реально прочитано
     * @return {@code true}, если все байты сигнатуры совпали
     */
    public boolean matches(byte[] header, int length) {
        if (offset + bytes.length > length) {
            return false; // файл слишком короткий
        }
        for (int i = 0; i < bytes.length; i++) {
            int fileByte = header[offset + i] & 0xFF; // байт в Java со знаком, переводим в 0..255
            if (bytes[i] != ANY_BYTE && bytes[i] != fileByte) {
                return false;
            }
        }
        return true;
    }

    /**
     * Проверяет, подходит ли расширение к этому формату.
     *
     * @param extension расширение без точки
     * @return {@code true}, если расширение есть в списке
     */
    public boolean hasExtension(String extension) {
        for (String ext : extensions) {
            if (ext.equalsIgnoreCase(extension)) {
                return true;
            }
        }
        return false;
    }

    /** @return основное расширение формата */
    public String getMainExtension() {
        return extensions[0];
    }

    /** @return все допустимые расширения */
    public String[] getExtensions() {
        return extensions;
    }

    /** @return описание формата */
    public String getDescription() {
        return description;
    }

    /** @return смещение сигнатуры в байтах */
    public int getOffset() {
        return offset;
    }

    /** @return длина сигнатуры в байтах */
    public int getLength() {
        return bytes.length;
    }

    /** @return байты сигнатуры в виде строки, например {@code "89 50 4E 47"} */
    public String getHexString() {
        StringBuilder sb = new StringBuilder();
        for (int b : bytes) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(b == ANY_BYTE ? "??" : String.format("%02X", b));
        }
        return sb.toString();
    }
}
