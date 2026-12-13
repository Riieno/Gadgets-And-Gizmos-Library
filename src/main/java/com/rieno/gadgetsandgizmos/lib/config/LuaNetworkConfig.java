package com.rieno.gadgetsandgizmos.lib.config;

import com.rieno.gadgetsandgizmos.lib.script.ScriptNetworkPolicy;
import net.neoforged.neoforge.common.ModConfigSpec;

// Keep Lua network permissions and transfer limits under server control
public final class LuaNetworkConfig{
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ALLOW_LOCAL_CONNECTIONS;
    public static final ModConfigSpec.IntValue HTTP_MAX_TRANSFER_BYTES, WEBSOCKET_MAX_MESSAGE_BYTES;
    static{
        var builder = new ModConfigSpec.Builder();
        builder.comment("Server settings for LuaJ HTTP and WebSocket APIs. Native CC:Tweaked uses its own server configuration.")
                .push("lua").push("network");
        ALLOW_LOCAL_CONNECTIONS = builder.comment("Allow HTTP/HTTPS and WS/WSS connections to localhost, loopback and private LAN addresses.",
                        "Disabled by default. Applies to all LuaJ nodes on this server.")
                .translation("gadgetsngizmos.configuration.lua.network.allowLocalConnections")
                .define("allowLocalConnections", false);
        HTTP_MAX_TRANSFER_BYTES = builder.comment("Maximum bytes in an HTTP request body or response body. Default: 256 KiB.")
                .translation("gadgetsngizmos.configuration.lua.network.httpMaxTransferBytes")
                .defineInRange("httpMaxTransferBytes", ScriptNetworkPolicy.DEFAULT_LIMIT, 1024, ScriptNetworkPolicy.MAX_LIMIT);
        WEBSOCKET_MAX_MESSAGE_BYTES = builder.comment("Maximum bytes in one incoming or outgoing WebSocket message, including all fragments. Default: 256 KiB.")
                .translation("gadgetsngizmos.configuration.lua.network.websocketMaxMessageBytes")
                .defineInRange("websocketMaxMessageBytes", ScriptNetworkPolicy.DEFAULT_LIMIT, 1024, ScriptNetworkPolicy.MAX_LIMIT);
        builder.pop(2); SPEC = builder.build();
    }
    private LuaNetworkConfig(){}

    public static ScriptNetworkPolicy policy(){
        return SPEC.isLoaded() ? new ScriptNetworkPolicy(ALLOW_LOCAL_CONNECTIONS.get(), HTTP_MAX_TRANSFER_BYTES.get(), WEBSOCKET_MAX_MESSAGE_BYTES.get())
                : ScriptNetworkPolicy.DEFAULT;
    }
}
