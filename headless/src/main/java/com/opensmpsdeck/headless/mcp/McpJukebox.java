package com.opensmpsdeck.headless.mcp;

import com.google.gson.JsonObject;
import com.opensmpsdeck.headless.Jukebox;
import com.opensmpsdeck.headless.rom.RomLibrary;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;

import static com.opensmpsdeck.headless.mcp.McpArguments.flag;
import static com.opensmpsdeck.headless.mcp.McpArguments.string;

final class McpJukebox {
    private McpJukebox() {}

    static JsonObject export(JsonObject args) throws IOException {
        if (!args.has("projects") || !args.get("projects").isJsonArray())
            throw new IllegalArgumentException("projects must be an array of absolute paths");
        var sources = new ArrayList<Path>();
        for (var element : args.getAsJsonArray("projects")) sources.add(McpPaths.project(element.getAsString()));
        Integer slot = args.has("slot") ? integer(args, "slot") : null;
        String driver = args.has("driver") ? string(args, "driver") : null;
        Integer autoplay = 0;
        if (args.has("autoplay")) {
            int song = integer(args, "autoplay");
            autoplay = song == 0 ? null : song - 1;
        }
        return Jukebox.export(RomLibrary.userLibrary(), sources,
                args.has("rom") ? McpPaths.absolute(string(args, "rom")) : null,
                McpPaths.absolute(string(args, "out")),
                new Jukebox.Options(driver, slot, flag(args, "loop"), autoplay), flag(args, "force"));
    }

    private static int integer(JsonObject args, String field) {
        try {
            return args.get(field).getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException invalid) {
            throw new IllegalArgumentException(field + " must be an integer");
        }
    }
}
