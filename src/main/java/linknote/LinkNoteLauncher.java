package linknote;
/** Plain launcher avoids the Java launcher special case for Application subclasses on a classpath. */
public final class LinkNoteLauncher {
    private LinkNoteLauncher() { }
    public static void main(String[] args) { LinkNoteApp.main(args); }
}
