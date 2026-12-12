package linknote.ai;
import java.util.UUID;
public record AIResultEnvelope<R>(UUID taskId, NoteSnapshot snapshot, String mode, R result) { }
