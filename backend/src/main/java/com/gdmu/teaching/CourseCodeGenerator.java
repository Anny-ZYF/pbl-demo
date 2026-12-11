package com.gdmu.teaching;

import java.security.SecureRandom;

/**
 * 服务端生成课程代码：固定 8 位，恰好 4 个大写英文字母与 4 个数字，位置随机打乱。
 * 不接受客户端指定代码，避免伪造或重复的课程编号。
 */
public final class CourseCodeGenerator {
    public static final int LENGTH = 8;
    public static final int LETTER_COUNT = 4;
    private static final char[] LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
    private static final char[] DIGITS = "0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private CourseCodeGenerator() {
    }

    public static String generate() {
        char[] chars = new char[LENGTH];
        for (int index = 0; index < LETTER_COUNT; index += 1) {
            chars[index] = LETTERS[RANDOM.nextInt(LETTERS.length)];
        }
        for (int index = LETTER_COUNT; index < LENGTH; index += 1) {
            chars[index] = DIGITS[RANDOM.nextInt(DIGITS.length)];
        }
        // Fisher-Yates：把 4 个字母和 4 个数字的位置随机打乱，而不是固定「字母在前、数字在后」
        for (int index = LENGTH - 1; index > 0; index -= 1) {
            int swapWith = RANDOM.nextInt(index + 1);
            char temp = chars[index];
            chars[index] = chars[swapWith];
            chars[swapWith] = temp;
        }
        return new String(chars);
    }
}
