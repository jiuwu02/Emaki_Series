package emaki.jiuwu.craft.storage.persistence;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.inventory.ItemStack;

public final class StorageDataFile {

    private static final String DATA_FILE_NAME = "storage.dat";
    private static final DateTimeFormatter QUARANTINE_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);

    public record Record(ItemStack template, long amount, long stackLimit) {
    }

    public record ReservationOpRecord(ItemStack template, long delta) {
    }

    public record ReservationRecord(UUID reservationId, long expiresAtMillis, List<ReservationOpRecord> ops) {
    }

    public record LoadResult(List<Record> records, List<ReservationRecord> reservations, int corruptRecords,
            Path quarantineTarget, boolean truncated, String truncationDetail) {

        public static LoadResult empty() {
            return new LoadResult(List.of(), List.of(), 0, null, false, null);
        }

        public boolean hasCorruption() {
            return corruptRecords > 0;
        }
    }

    private record ReservationSection(List<ReservationRecord> reservations, boolean truncated, String detail) {
    }

    private final Path dataRoot;
    private final Path quarantineRoot;

    public StorageDataFile(Path dataRoot, Path quarantineRoot) {
        this.dataRoot = dataRoot;
        this.quarantineRoot = quarantineRoot;
    }

    public Path playerDirectory(UUID playerId) {
        return dataRoot.resolve(playerId.toString());
    }

    public Path dataFile(UUID playerId) {
        return playerDirectory(playerId).resolve(DATA_FILE_NAME);
    }

    public LoadResult load(UUID playerId) throws IOException {
        Path file = dataFile(playerId);
        if (!Files.isRegularFile(file)) {
            return LoadResult.empty();
        }
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            return parse(playerId, in);
        }
    }

    public LoadResult decode(UUID playerId, byte[] content) throws IOException {
        if (content == null || content.length == 0) {
            return LoadResult.empty();
        }
        return parse(playerId, new ByteArrayInputStream(content));
    }

    private LoadResult parse(UUID playerId, InputStream in) throws IOException {
        if (StorageCodec.readHeaderVersion(in) != StorageCodec.FORMAT_VERSION) {
            return LoadResult.empty();
        }
        List<Record> records = new ArrayList<>();
        List<ReservationRecord> reservations = new ArrayList<>();
        List<byte[]> corrupt = new ArrayList<>();
        boolean truncated = false;
        String truncationDetail = null;
        long declared = StorageCodec.readVarLong(in);
        for (long index = 0; index < declared; index++) {
            byte[] payload;
            long amount;
            long stackLimit;
            try {
                payload = StorageCodec.readItemPayload(in);
                amount = StorageCodec.readVarLong(in);
                stackLimit = StorageCodec.readVarLong(in);
            } catch (IOException framingFailure) {
                truncated = true;
                truncationDetail = "第 " + index + " 条记录框架被截断: " + describe(framingFailure);
                break;
            }
            try {
                ItemStack template = StorageCodec.decodeItem(payload);
                if (template == null || template.getType().isAir()) {
                    corrupt.add(StorageCodec.reframe(payload));
                    continue;
                }
                template.setAmount(1);
                records.add(new Record(template, amount, stackLimit));
            } catch (RuntimeException decodeFailure) {
                corrupt.add(StorageCodec.reframe(payload));
            }
        }
        if (!truncated) {
            ReservationSection section = readReservations(in);
            reservations.addAll(section.reservations());
            if (section.truncated()) {
                truncated = true;
                truncationDetail = "预留区被截断: " + section.detail();
            }
        }
        Path quarantine = corrupt.isEmpty() ? null : quarantine(playerId, corrupt);
        return new LoadResult(records, reservations, corrupt.size(), quarantine, truncated,
                truncationDetail);
    }

    private ReservationSection readReservations(InputStream in) throws IOException {
        long declared;
        try {
            declared = StorageCodec.readVarLong(in);
        } catch (IOException missingSection) {
            return new ReservationSection(List.of(), false, null);
        }
        List<ReservationRecord> reservations = new ArrayList<>();
        for (long index = 0; index < declared; index++) {
            try {
                UUID reservationId = StorageCodec.readUuid(in);
                long expiresAt = StorageCodec.readVarLong(in);
                long opCount = StorageCodec.readVarLong(in);
                List<ReservationOpRecord> ops = new ArrayList<>((int) Math.min(opCount, 2048L));
                boolean usable = true;
                for (long opIndex = 0; opIndex < opCount; opIndex++) {
                    byte[] payload = StorageCodec.readItemPayload(in);
                    int sign = in.read();
                    long magnitude = StorageCodec.readVarLong(in);
                    if (sign < 0) {
                        throw new IOException("预留操作符号被截断");
                    }
                    try {
                        ItemStack template = StorageCodec.decodeItem(payload);
                        if (template == null || template.getType().isAir()) {
                            usable = false;
                            continue;
                        }
                        template.setAmount(1);
                        ops.add(new ReservationOpRecord(template, sign == 1 ? -magnitude : magnitude));
                    } catch (RuntimeException decodeFailure) {
                        usable = false;
                    }
                }
                if (usable && !ops.isEmpty()) {
                    reservations.add(new ReservationRecord(reservationId, expiresAt, ops));
                }
            } catch (IOException framingFailure) {
                return new ReservationSection(reservations, true,
                        "第 " + index + " 条预留框架被截断: " + describe(framingFailure));
            }
        }
        return new ReservationSection(reservations, false, null);
    }

    public void save(UUID playerId, List<Record> records, List<ReservationRecord> reservations) throws IOException {
        Path directory = playerDirectory(playerId);
        Files.createDirectories(directory);
        Path target = directory.resolve(DATA_FILE_NAME);
        Files.write(target, encode(records, reservations));
    }

    public byte[] encode(List<Record> records, List<ReservationRecord> reservations) throws IOException {
        List<ReservationRecord> holds = reservations == null ? List.of() : reservations;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        StorageCodec.writeHeader(buffer);
        StorageCodec.writeVarLong(buffer, records.size());
        for (Record record : records) {
            StorageCodec.writeItem(buffer, record.template());
            StorageCodec.writeVarLong(buffer, Math.max(0L, record.amount()));
            StorageCodec.writeVarLong(buffer, Math.max(0L, record.stackLimit()));
        }
        StorageCodec.writeVarLong(buffer, holds.size());
        for (ReservationRecord reservation : holds) {
            StorageCodec.writeUuid(buffer, reservation.reservationId());
            StorageCodec.writeVarLong(buffer, Math.max(0L, reservation.expiresAtMillis()));
            StorageCodec.writeVarLong(buffer, reservation.ops().size());
            for (ReservationOpRecord op : reservation.ops()) {
                StorageCodec.writeItem(buffer, op.template());
                buffer.write(op.delta() < 0L ? 1 : 0);
                StorageCodec.writeVarLong(buffer, Math.abs(op.delta()));
            }
        }
        byte[] payload = buffer.toByteArray();
        verify(new ByteArrayInputStream(payload), records.size(), holds.size());
        return payload;
    }

    private void verify(InputStream in, int expected, int expectedHolds) throws IOException {
        StorageCodec.readHeader(in);
        long declared = StorageCodec.readVarLong(in);
        if (declared != expected) {
            throw new IOException("校验失败: 文件头声明 " + declared
                    + " 条记录, 实际写入 " + expected + " 条");
        }
        for (long index = 0; index < declared; index++) {
            StorageCodec.readItemPayload(in);
            StorageCodec.readVarLong(in);
            StorageCodec.readVarLong(in);
        }
        long declaredHolds = StorageCodec.readVarLong(in);
        if (declaredHolds != expectedHolds) {
            throw new IOException("校验失败: 文件头声明 " + declaredHolds
                    + " 条预留, 实际写入 " + expectedHolds + " 条");
        }
        for (long index = 0; index < declaredHolds; index++) {
            StorageCodec.readUuid(in);
            StorageCodec.readVarLong(in);
            long opCount = StorageCodec.readVarLong(in);
            for (long opIndex = 0; opIndex < opCount; opIndex++) {
                StorageCodec.readItemPayload(in);
                if (in.read() < 0) {
                    throw new IOException("校验失败: 预留操作符号被截断");
                }
                StorageCodec.readVarLong(in);
            }
        }
        if (in.read() >= 0) {
            throw new IOException("校验失败: 在 " + declared + " 条记录之后存在多余字节");
        }
    }

    private static String describe(Throwable throwable) {
        String message = throwable.getMessage();
        return throwable.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : " " + message);
    }

    private Path quarantine(UUID playerId, List<byte[]> frames) throws IOException {
        Files.createDirectories(quarantineRoot);
        String stamp = LocalDateTime.now().format(QUARANTINE_STAMP);
        Path target = quarantineRoot.resolve(playerId + "-" + stamp + ".dat");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        StorageCodec.writeHeader(buffer);
        StorageCodec.writeVarLong(buffer, frames.size());
        for (byte[] frame : frames) {
            buffer.write(frame);
        }
        Files.write(target, buffer.toByteArray());
        return target;
    }
}
