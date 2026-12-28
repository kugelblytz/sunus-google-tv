package de.kugelblytz.sunustv;

final class Policy {
    static boolean resume(boolean wanted, boolean local, boolean paired, String id) {
        return wanted && local && paired && !id.isEmpty();
    }

    static boolean canStart(String id, boolean local, boolean paired, boolean consent) {
        return !id.isEmpty() && (local ? paired : consent);
    }

    static boolean retry(int failures, boolean cancelled) {
        return !cancelled && failures < 5;
    }

    static boolean validPcm(String header) {
        return header.matches("PCM 48000 2 [0-9]{1,9}");
    }

    static boolean validCode(String code) {
        return code.matches("[0-9]{6}");
    }
}
