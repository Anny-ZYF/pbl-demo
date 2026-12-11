package com.gdmu.teaching;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CourseCodeGeneratorTest {

    @Test
    void generatesExactlyFourLettersAndFourDigits() {
        for (int index = 0; index < 500; index += 1) {
            String code = CourseCodeGenerator.generate();
            assertEquals(CourseCodeGenerator.LENGTH, code.length());
            assertTrue(code.matches("[A-Z0-9]{8}"), "非法课程代码：" + code);
            assertEquals(4, code.chars().filter(Character::isLetter).count(), "应有 4 个大写字母：" + code);
            assertEquals(4, code.chars().filter(Character::isDigit).count(), "应有 4 个数字：" + code);
        }
    }

    @Test
    void shufflesLetterAndDigitPositions() {
        boolean digitInFirstHalf = false;
        boolean letterInLastHalf = false;
        for (int index = 0; index < 200; index += 1) {
            String code = CourseCodeGenerator.generate();
            digitInFirstHalf |= Character.isDigit(code.charAt(0)) || Character.isDigit(code.charAt(1));
            letterInLastHalf |= Character.isLetter(code.charAt(6)) || Character.isLetter(code.charAt(7));
        }
        assertTrue(digitInFirstHalf && letterInLastHalf,
                "字母与数字的位置应随机打乱，不能固定为字母在前、数字在后");
    }

    @Test
    void generatesDistinctCodesInSmallBatch() {
        Set<String> codes = new HashSet<>();
        for (int index = 0; index < 300; index += 1) {
            codes.add(CourseCodeGenerator.generate());
        }
        assertEquals(300, codes.size());
    }
}
