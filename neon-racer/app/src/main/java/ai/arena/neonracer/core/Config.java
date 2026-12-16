package ai.arena.neonracer.core;

/** Static configuration: online leaderboard endpoint and player naming. */
public final class Config {

    /** Supabase REST endpoint for the global leaderboard (RLS: public insert + select). */
    public static final String LEADERBOARD_URL =
            "https://ujxtcbkbhctzgnoeldbc.supabase.co/rest/v1/leaderboard";

    /** Supabase publishable (anon-class) API key, safe to embed in the client. */
    public static final String LEADERBOARD_KEY =
            "sb_publishable_u5GLbfmSG6Yt2lpQunys1w_2J1uYv1w";

    public static final int LEADERBOARD_LIMIT = 5;
    public static final int NAME_MAX = 12;

    private Config() {
    }
}
