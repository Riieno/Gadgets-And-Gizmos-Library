package com.rieno.gadgetsandgizmos.lib.database;

import com.rieno.gadgetsandgizmos.lib.script.LuaJRuntimes;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipInputStream;

public final class SqliteRuntimeChecks{
    private static int checks;
    private static void check(boolean value, String message){
        if(!value) throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args) throws Exception{
        check(SqliteConnections.hasBundledDriverResource(), "The plain SQLite runtime is packaged");
        check(SqliteConnections.class.getResource("runtime/sqlite-jdbc.jar.bin") == null,
                "The old SQLite binary wrapper is absent");
        check(LuaJRuntimes.class.getResource("runtime/luaj-runtime.jar.bin") == null,
                "The old LuaJ binary wrapper is absent");
        Set<String> platforms = new HashSet<>();
        try(var input = SqliteConnections.class.getResourceAsStream("/META-INF/libraries/sqlite-jdbc.jar")){
            check(input != null, "The SQLite archive has a normal jar resource name");
            try(var jar = new ZipInputStream(input)){
                boolean jdbc = false, license = false;
                for(var entry = jar.getNextEntry(); entry != null; entry = jar.getNextEntry()){
                    String name = entry.getName();
                    jdbc |= name.equals("org/sqlite/JDBC.class");
                    license |= name.toUpperCase(java.util.Locale.ROOT).contains("LICENSE");
                    if(entry.isDirectory() || !name.startsWith("org/sqlite/native/")) continue;
                    String platform = name.split("/")[3];
                    check(Set.of("Windows", "Mac", "Linux", "Linux-Musl").contains(platform),
                            "Only desktop SQLite platforms are packaged: " + platform);
                    platforms.add(platform);
                }
                check(jdbc && license, "Driver code and upstream license notices remain available");
            }
        }
        check(platforms.equals(Set.of("Windows", "Mac", "Linux", "Linux-Musl")),
                "Windows, macOS, glibc Linux and musl Linux retain native support");
        try(var input = LuaJRuntimes.class.getResourceAsStream("/META-INF/libraries/luaj-jse.jar")){
            check(input != null, "The LuaJ archive has a normal jar resource name");
            try(var jar = new ZipInputStream(input)){
                boolean globals = false;
                for(var entry = jar.getNextEntry(); entry != null; entry = jar.getNextEntry()){
                    globals |= entry.getName().equals("org/luaj/vm2/Globals.class");
                }
                check(globals, "The plain LuaJ archive contains the interpreter");
            }
        }
        check(LuaJRuntimes.referenceComplexity("local total=0; for i=1,10 do total=total+i end return total").loadNanos() > 0,
                "The isolated Lua compiler loads from the plain bundled jar");
        byte[] payload = {0, 1, 2, 127, (byte)255};
        try(var connection = SqliteConnections.connect("jdbc:sqlite::memory:")){
            check(SqliteConnections.isUsingBundledDriver(), "This check exercises the filtered bundled native driver");
            try(var statement = connection.createStatement()){
                statement.executeUpdate("CREATE TABLE distribution_check (name TEXT PRIMARY KEY, payload BLOB NOT NULL)");
            }
            try(var insert = connection.prepareStatement("INSERT INTO distribution_check VALUES (?, ?)")){
                insert.setString(1, "Music \u266b"); insert.setBytes(2, payload);
                check(insert.executeUpdate() == 1, "Native SQLite executes prepared inserts");
            }
            try(var statement = connection.createStatement(); var result = statement.executeQuery("SELECT name, payload, sqlite_version() FROM distribution_check")){
                check(result.next() && result.getString(1).equals("Music \u266b") && Arrays.equals(result.getBytes(2), payload),
                        "The repackaged driver round-trips Unicode and binary data");
                check(result.getString(3).equals("3.46.1"), "The expected SQLite native engine is loaded");
                check(!result.next(), "The result set closes normally");
            }
        }
        System.out.println("SQLite distribution/runtime checks passed: " + checks + " assertions");
    }
}
