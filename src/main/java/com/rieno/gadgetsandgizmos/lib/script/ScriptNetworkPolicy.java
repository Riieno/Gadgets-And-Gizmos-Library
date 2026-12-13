package com.rieno.gadgetsandgizmos.lib.script;

import java.net.InetAddress;
import java.net.URI;
import java.util.Set;

// Share address permissions and byte limits across script network transports
public record ScriptNetworkPolicy(boolean allowLocalConnections, int httpMaxTransferBytes, int websocketMaxMessageBytes){
    public static final int DEFAULT_LIMIT = 256 * 1024, MAX_LIMIT = 16 * 1024 * 1024;
    public static final ScriptNetworkPolicy DEFAULT = new ScriptNetworkPolicy(false, DEFAULT_LIMIT, DEFAULT_LIMIT);

    public ScriptNetworkPolicy{
        if(httpMaxTransferBytes < 1 || httpMaxTransferBytes > MAX_LIMIT || websocketMaxMessageBytes < 1 || websocketMaxMessageBytes > MAX_LIMIT)
            throw new IllegalArgumentException("Network transfer limits must be between 1 and " + MAX_LIMIT + " bytes");
    }

    public void validate(URI uri, boolean websocket) throws java.io.IOException{
        if(uri.getScheme() == null || !Set.of(websocket ? "ws" : "http", websocket ? "wss" : "https").contains(uri.getScheme().toLowerCase(java.util.Locale.ROOT)) || uri.getHost() == null || uri.getUserInfo() != null)
            throw new IllegalArgumentException(websocket ? "Expected a WS or WSS URL" : "Expected an HTTP or HTTPS URL");
        for(InetAddress address : InetAddress.getAllByName(uri.getHost())){
            byte[] bytes = address.getAddress();
            if(address.isAnyLocalAddress() || address.isMulticastAddress()) throw new IllegalArgumentException("Unspecified and multicast network addresses are unavailable");
            if(!allowLocalConnections && (address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                    || bytes.length == 16 && (bytes[0] & 0xFE) == 0xFC))
                throw new IllegalArgumentException("Local network connections are disabled; enable lua.network.allowLocalConnections in gadgetsngizmos-lua-server.toml");
        }
    }
}
