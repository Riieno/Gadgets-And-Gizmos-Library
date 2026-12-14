package com.rieno.gadgetsandgizmos.lib.database;

import com.rieno.gadgetsandgizmos.lib.nbt.CompressedTagCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;

// Exercise document failures against real SQLite transactions without touching a world database.
public final class DocumentRecoveryRegressionChecks{
    private static final SqliteDocumentSnapshots snapshots = new SqliteDocumentSnapshots("test_recovery");
    private DocumentRecoveryRegressionChecks(){}

    public static void main(String[] args) throws Exception{
        legacyDocuments();
        longTextDocuments();
        malformedDocuments();
        invalidDocuments();
        try(Connection connection = SqliteConnections.connect("jdbc:sqlite::memory:")){
            snapshots.install(connection);
            try(var statement = connection.createStatement()){ statement.execute("CREATE TABLE primary_data (id TEXT PRIMARY KEY, document BLOB NOT NULL)"); }
            successfulCheckpoint(connection);
            failedTransaction(connection);
            damagedLatest(connection);
            allCheckpointsDamaged(connection);
            independentDocuments(connection);
            retainedLimit(connection);
        }
        System.out.println("All ten document recovery regression checks passed.");
    }

    private static CompoundTag document(int revision){
        CompoundTag root = new CompoundTag(); root.putString("CustomName", "Retained controller"); root.putInt("Revision", revision);
        CompoundTag graph = new CompoundTag(); graph.putString("LuaSource", "local data = '" + "\u0000\u20ac\ud83d\ude00".repeat(30_000) + "'");
        graph.putString("HudProjectorText", "HUD".repeat(30_000)); graph.putInt("Nodes", 2000);
        root.put("Draft", graph); root.put("Active", graph.copy());
        ListTag history = new ListTag(); CompoundTag version = new CompoundTag();
        version.putInt("Revision", revision - 1); version.put("Graph", graph.copy()); history.add(version); root.put("Versions", history);
        root.putDouble("PidIntegral", .25); root.putBoolean("Configured", true);
        return root;
    }

    private static void legacyDocuments() throws Exception{
        CompoundTag root = new CompoundTag(); root.putString("Name", "Legacy"); root.putLong("Position", 1234567890L);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); NbtIo.writeCompressed(root, bytes);
        require(root.equals(CompressedTagCodec.decode(bytes.toByteArray())), "Legacy compressed NBT is no longer readable");
        byte[] encoded = CompressedTagCodec.encode(root);
        require(root.equals(NbtIo.readCompressed(new ByteArrayInputStream(encoded), NbtAccounter.unlimitedHeap())), "Short documents no longer use ordinary gzip NBT");
        System.out.println("PASS: Existing compressed NBT and ordinary short-string saves remain compatible");
    }

    private static void longTextDocuments() throws Exception{
        CompoundTag root = document(1);
        ListTag texts = new ListTag(); texts.add(StringTag.valueOf("short")); texts.add(StringTag.valueOf("\ud800\u0000\u20ac".repeat(30_000)));
        root.put("TextList", texts);
        ListTag nested = new ListTag(); nested.add(texts.copy()); root.put("NestedList", nested);
        root.putByteArray("Data", new byte[]{0, 1, -1}); root.putString("TextPaths", "Caller-owned marker name");
        CompoundTag before = root.copy();
        require(root.equals(CompressedTagCodec.decode(CompressedTagCodec.encode(root))), "Long Lua/HUD text or typed lists changed after serialization");
        require(root.equals(before), "Encoding changed live graph data");
        System.out.println("PASS: Large Lua, HUD text, history, nested typed lists, nulls and surrogate code units round-trip exactly");
    }

    private static void malformedDocuments() throws Exception{
        byte[] valid = CompressedTagCodec.encode(document(1));
        for(byte[] bytes : new byte[][]{new byte[0], {1, 2, 3}, Arrays.copyOf(valid, valid.length / 2)}){
            try{ CompressedTagCodec.decode(bytes); throw new AssertionError("Malformed data silently became an empty document"); }
            catch(IOException expected){}
        }
        System.out.println("PASS: Missing, damaged and truncated blobs fail explicitly");
    }

    private static void invalidDocuments() throws Exception{
        CompoundTag badKey = new CompoundTag(); badKey.putString("k".repeat(70_000), "value");
        CompoundTag deep = new CompoundTag(), child = deep;
        for(int idx = 0; idx < 520; idx++){ CompoundTag next = new CompoundTag(); child.put("Child", next); child = next; }
        for(CompoundTag invalid : new CompoundTag[]{badKey, deep}){
            try{ CompressedTagCodec.encode(invalid); throw new AssertionError("Unsupported document became a successful empty save"); }
            catch(IOException expected){}
        }
        System.out.println("PASS: Oversized keys and excessive nesting are rejected before a save");
    }

    private static void commit(Connection connection, String id, CompoundTag document) throws Exception{
        connection.setAutoCommit(false);
        try{
            try(var statement = connection.prepareStatement("INSERT INTO primary_data VALUES (?, ?) ON CONFLICT(id) DO UPDATE SET document=excluded.document")){
                statement.setString(1, id); statement.setBytes(2, CompressedTagCodec.encode(document)); statement.executeUpdate();
            }
            snapshots.save(connection, id, document); connection.commit();
        }catch(Exception ex){ connection.rollback(); throw ex; }
        finally{ connection.setAutoCommit(true); }
    }

    private static void successfulCheckpoint(Connection connection) throws Exception{
        CompoundTag root = document(1); commit(connection, "controller", root);
        require(root.equals(snapshots.load(connection, "controller")) && snapshots.contains(connection, "controller"), "Checkpoint omitted controller data");
        try(var statement = connection.createStatement()){ statement.executeUpdate("DELETE FROM primary_data WHERE id='controller'"); }
        require(root.equals(snapshots.load(connection, "controller")), "Deleting a primary record deleted its independent recovery document");
        System.out.println("PASS: Complete controller setup, graph and version history survive loss of the primary record");
    }

    private static void failedTransaction(Connection connection) throws Exception{
        CompoundTag previous = document(1); commit(connection, "atomic", previous);
        connection.setAutoCommit(false);
        try{
            try(var statement = connection.createStatement()){ statement.executeUpdate("UPDATE primary_data SET document=X'0000' WHERE id='atomic'"); }
            CompoundTag invalid = document(2); invalid.putString("k".repeat(70_000), "invalid");
            try{ snapshots.save(connection, "atomic", invalid); throw new AssertionError("Failed checkpoint was accepted"); }
            catch(SQLException expected){ connection.rollback(); }
        }finally{ connection.setAutoCommit(true); }
        try(var statement = connection.createStatement(); var result = statement.executeQuery("SELECT document FROM primary_data WHERE id='atomic'")){
            require(result.next() && previous.equals(CompressedTagCodec.decode(result.getBytes(1))), "Failed checkpoint changed the primary document");
        }
        require(previous.equals(snapshots.load(connection, "atomic")), "Failed checkpoint replaced recovery data");
        try{ snapshots.save(connection, "atomic", previous); throw new AssertionError("Checkpoint allowed a non-atomic save"); }
        catch(SQLException expected){}
        System.out.println("PASS: Failed encoding rolls back primary changes and preserves the last-good checkpoint");
    }

    private static void damagedLatest(Connection connection) throws Exception{
        commit(connection, "damaged", document(1)); commit(connection, "damaged", document(2));
        try(var statement = connection.createStatement()){
            statement.executeUpdate("UPDATE test_recovery SET document=X'0000' WHERE sequence=(SELECT MAX(sequence) FROM test_recovery WHERE document_id='damaged')");
        }
        require(document(1).equals(snapshots.load(connection, "damaged")), "Damaged newest checkpoint prevented recovery from the previous one");
        System.out.println("PASS: Checksum failure in the latest checkpoint falls back to the previous intact revision");
    }

    private static void allCheckpointsDamaged(Connection connection) throws Exception{
        try(var statement = connection.createStatement()){ statement.executeUpdate("UPDATE test_recovery SET document=X'0000' WHERE document_id='damaged'"); }
        try{ snapshots.load(connection, "damaged"); throw new AssertionError("Unavailable recovery data became default state"); }
        catch(SQLException expected){}
        require(snapshots.contains(connection, "damaged"), "Failed recovery deleted damaged records");
        require(snapshots.load(connection, "missing") == null, "A missing identity loaded another controller");
        System.out.println("PASS: Unrecoverable records fail without deletion or substitution with defaults");
    }

    private static void independentDocuments(Connection connection) throws Exception{
        CompoundTag other = document(10); other.putString("CustomName", "Other controller"); commit(connection, "other", other);
        require(other.equals(snapshots.load(connection, "other")) && document(1).equals(snapshots.load(connection, "controller")), "Controller identities shared recovery state");
        System.out.println("PASS: Separate controller identities preserve independent names and programs");
    }

    private static void retainedLimit(Connection connection) throws Exception{
        for(int idx = 1; idx <= 5; idx++) commit(connection, "bounded", document(idx));
        commit(connection, "bounded", document(5));
        try(var statement = connection.createStatement(); var result = statement.executeQuery("SELECT COUNT(*) FROM test_recovery WHERE document_id='bounded'")){
            require(result.next() && result.getInt(1) == 2, "Repeated saves grew checkpoints without bound");
        }
        require(document(5).equals(snapshots.load(connection, "bounded")), "Checkpoint rotation lost the latest document");
        System.out.println("PASS: Two last-good checkpoints are retained; unchanged saves add no duplicates");
    }

    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
