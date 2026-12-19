package client;

import common.Role;

/** Turns a Role into the text the screens show: SHIFT_MANAGER becomes "Shift manager". */
final class RoleNames {

    private RoleNames() {
    }

    static String of(Role role) {
        String text = role.name().replace('_', ' ').toLowerCase();
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
