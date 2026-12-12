package linknote.ai;
import java.util.UUID;
/** Local binding; revision changes even if text is edited back to its old value. */
public record NoteSnapshot(UUID vaultSession, UUID noteId, long editRevision,
                           String body, String metadata, String diskFingerprint) { }
