package com.rieno.gadgetsandgizmos.lib.script;

// Boot a script in its own terminal VM and retain the shell after the program returns
public final class ScriptTerminalOs{
    private ScriptTerminalOs(){}
    public static String source(String source, String path){
        String res = "term.attach()\nlocal function program()\n" + source + "\nend\ngizmosOS.boot(program, "
                + LuaScripts.value(com.rieno.gadgetsandgizmos.lib.graph.GraphValue.of(path)) + ")";
        if(res.length() > LuaScripts.MAX_SOURCE_LENGTH) throw new IllegalArgumentException("The script is too large for a terminal VM");
        return res;
    }
}
