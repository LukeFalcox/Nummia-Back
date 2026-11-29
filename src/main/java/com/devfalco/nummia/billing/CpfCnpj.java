package com.devfalco.nummia.billing;

/** Validação de CPF e CNPJ (dígitos verificadores). */
public final class CpfCnpj {

    private CpfCnpj() {
    }

    public static String digits(String value) {
        return value == null ? "" : value.replaceAll("\\D", "");
    }

    public static boolean isValid(String value) {
        String d = digits(value);
        if (d.length() == 11) {
            return !d.chars().allMatch(c -> c == d.charAt(0))
                    && check(d, 9, 10) && check(d, 10, 11);
        }
        if (d.length() == 14) {
            return !d.chars().allMatch(c -> c == d.charAt(0))
                    && cnpjCheck(d, 12) && cnpjCheck(d, 13);
        }
        return false;
    }

    private static boolean check(String d, int len, int weightStart) {
        int sum = 0;
        for (int i = 0; i < len; i++) {
            sum += (d.charAt(i) - '0') * (weightStart - i);
        }
        int digit = (sum * 10) % 11 % 10;
        return digit == d.charAt(len) - '0';
    }

    private static boolean cnpjCheck(String d, int len) {
        int[] weights = len == 12
                ? new int[]{5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2}
                : new int[]{6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int sum = 0;
        for (int i = 0; i < len; i++) {
            sum += (d.charAt(i) - '0') * weights[i];
        }
        int rest = sum % 11;
        int digit = rest < 2 ? 0 : 11 - rest;
        return digit == d.charAt(len) - '0';
    }
}
