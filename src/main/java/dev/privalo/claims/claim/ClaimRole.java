package dev.privalo.claims.claim;

import java.util.Locale;

/**
 * Role of a player inside one claim. VISITOR is everyone without a role; OWNER is implicit (the claim owner)
 * and never stored in the member list.
 */
public enum ClaimRole {
    VISITOR,
    MEMBER,
    OFFICER,
    CO_OWNER,
    OWNER;

    public boolean atLeast(ClaimRole other) {
        return ordinal() >= other.ordinal();
    }

    /** Next role a member can be promoted to (null at CO_OWNER: ownership is only transferred). */
    public ClaimRole promoted() {
        return switch (this) {
            case VISITOR -> MEMBER;
            case MEMBER -> OFFICER;
            case OFFICER -> CO_OWNER;
            case CO_OWNER, OWNER -> null;
        };
    }

    /** Previous member role (null at MEMBER: below that the player is removed). */
    public ClaimRole demoted() {
        return switch (this) {
            case CO_OWNER -> OFFICER;
            case OFFICER -> MEMBER;
            case MEMBER, VISITOR, OWNER -> null;
        };
    }

    /** Key used in gui.yml → roles.&lt;key&gt; for the display name. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ClaimRole parse(String text) {
        if (text == null) {
            return MEMBER;
        }
        try {
            ClaimRole role = valueOf(text.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
            return role == OWNER || role == VISITOR ? MEMBER : role;
        } catch (IllegalArgumentException ex) {
            return MEMBER;
        }
    }

    /** Like {@link #parse} but keeps every value (flags.yml → min-role may say VISITOR or OWNER). */
    public static ClaimRole parseAny(String text, ClaimRole fallback) {
        if (text == null) {
            return fallback;
        }
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }
}
