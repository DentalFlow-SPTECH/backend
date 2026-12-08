package dental.flow.api.domain.user;

public record AccountPreferences(int textScale, Theme theme, boolean vlibrasEnabled) {
    public static final AccountPreferences DEFAULT = new AccountPreferences(100, Theme.LIGHT, false);

    public enum Theme {
        LIGHT, DARK, CONTRAST
    }
}
