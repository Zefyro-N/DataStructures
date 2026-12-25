/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 布局持久化（TASK-0016 §三-4 / UI-DESIGN §7）。
 *
 * <p>两条硬要求：
 * <ol>
 *   <li><b>与其它设置分开存</b>：{@code layout.json} 只放几何，
 *       调布局不会影响设置项；改设置也不会重置布局。</li>
 *   <li><b>文件损坏必须静默回落默认值</b>：便携版发给别人后，
 *       一个乱码文件绝不能导致启动失败。</li>
 * </ol>
 */
public final class LayoutStore {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 布局快照（全部有默认值；读不到就用默认）。 */
    public record Layout(double leftWidth, boolean leftCollapsed,
                         double stripWidth, boolean stripCollapsed,
                         String bottomState, String panelMode, double panelWidth,
                         double windowWidth, double windowHeight) {

        public static Layout defaults() {
            return new Layout(720, false, 180, false, "EXPANDED", "HIDDEN", 380, 1710, 1040);
        }
    }

    private final Path file;

    public LayoutStore() {
        this.file = path();
    }

    /** {@code %APPDATA%\StructView\layout.json}（非 Windows 退到 {@code ~/.structview/}）。 */
    public static Path path() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Path.of(appData, "StructView", "layout.json");
        }
        return Path.of(System.getProperty("user.home"), ".structview", "layout.json");
    }

    public Path file() {
        return file;
    }

    /** 读盘；任何异常（缺失、乱码、字段类型不对）都回落默认值，绝不抛给调用方。 */
    public Layout load() {
        Layout def = Layout.defaults();
        try {
            if (!Files.isRegularFile(file)) {
                return def;
            }
            JsonNode n = MAPPER.readTree(Files.readString(file, StandardCharsets.UTF_8));
            if (n == null || !n.isObject()) {
                return def;
            }
            return new Layout(
                    num(n, "leftWidth", def.leftWidth()),
                    bool(n, "leftCollapsed", def.leftCollapsed()),
                    num(n, "stripWidth", def.stripWidth()),
                    bool(n, "stripCollapsed", def.stripCollapsed()),
                    text(n, "bottomState", def.bottomState()),
                    text(n, "panelMode", def.panelMode()),
                    num(n, "panelWidth", def.panelWidth()),
                    num(n, "windowWidth", def.windowWidth()),
                    num(n, "windowHeight", def.windowHeight()));
        } catch (Exception e) {
            System.err.println("[layout] 读取失败，回落默认布局：" + e);
            return def;
        }
    }

    /** 写盘；失败只打一行日志（布局存不下不该影响使用）。 */
    public boolean save(Layout l) {
        try {
            Files.createDirectories(file.getParent());
            ObjectNode n = MAPPER.createObjectNode();
            n.put("leftWidth", l.leftWidth());
            n.put("leftCollapsed", l.leftCollapsed());
            n.put("stripWidth", l.stripWidth());
            n.put("stripCollapsed", l.stripCollapsed());
            n.put("bottomState", l.bottomState());
            n.put("panelMode", l.panelMode());
            n.put("panelWidth", l.panelWidth());
            n.put("windowWidth", l.windowWidth());
            n.put("windowHeight", l.windowHeight());
            Files.writeString(file, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(n),
                    StandardCharsets.UTF_8);
            return true;
        } catch (Exception e) {
            System.err.println("[layout] 写盘失败（忽略）：" + e);
            return false;
        }
    }

    private static double num(JsonNode n, String k, double def) {
        JsonNode v = n.get(k);
        return v != null && v.isNumber() ? v.asDouble() : def;
    }

    private static boolean bool(JsonNode n, String k, boolean def) {
        JsonNode v = n.get(k);
        return v != null && v.isBoolean() ? v.asBoolean() : def;
    }

    private static String text(JsonNode n, String k, String def) {
        JsonNode v = n.get(k);
        return v != null && v.isTextual() && !v.asText().isBlank() ? v.asText() : def;
    }
}
