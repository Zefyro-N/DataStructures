/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.driver;

import com.dsviz.core.check.Budget;
import com.dsviz.core.check.DsvizError;
import com.dsviz.core.event.Event;
import com.dsviz.core.event.TraceRecorder;
import com.dsviz.core.lexer.Lexer;
import com.dsviz.core.lexer.MacroExpander;
import com.dsviz.core.lexer.Token;
import com.dsviz.core.parser.Parser;
import com.dsviz.core.parser.ast.Ast;
import com.dsviz.core.runtime.Interpreter;
import com.dsviz.core.runtime.LValue;
import com.dsviz.core.runtime.Mem;
import com.dsviz.core.type.CType;
import com.dsviz.core.type.FieldInfo;
import com.dsviz.core.type.StructDef;
import com.dsviz.core.type.TypeChecker;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 编排层：源代码 → 宏展开 → 词法 → 语法 → 类型检查 → 入口选择 → 执行 → 事件流。
 *
 * <p>它是<b>唯一</b>知道「预置头 / 入口规则 / 启动配置」这些工程细节的地方；
 * 引擎其余部分对它们无感（DESIGN §5 分层铁律）。
 */
public final class Driver {

    private static final String PREAMBLE = loadPreamble();
    private static final int PREAMBLE_LINES = lineCount(PREAMBLE);

    private Driver() {
    }

    /** 一次运行的结果。 */
    public record RunResult(List<Event> events, DsvizError error,
                            boolean truncated, String truncationNote,
                            int deduped, String stdout,
                            String entry, int preambleLines) {

        public boolean ok() {
            return error == null;
        }
    }

    /** 只编译（供测试与 golden AST 使用）。 */
    public record CompileResult(Parser.Result parsed, TypeChecker.Checked checked, String expanded) {
    }

    public static String preamble() {
        return PREAMBLE;
    }

    public static int preambleLines() {
        return PREAMBLE_LINES;
    }

    // ============================ 编译 ============================

    public static CompileResult compile(String userCode, boolean injectPreamble) {
        String src = compose(userCode, injectPreamble);
        int offset = injectPreamble ? PREAMBLE_LINES : 0;
        String expanded = MacroExpander.expand(src, offset);
        List<Token> tokens = Lexer.lex(expanded, offset);
        Parser.Result parsed = Parser.parse(tokens);
        TypeChecker.Checked checked = TypeChecker.check(parsed);
        return new CompileResult(parsed, checked, expanded);
    }

    private static String compose(String userCode, boolean injectPreamble) {
        if (!injectPreamble) {
            return userCode;
        }
        return PREAMBLE + userCode;
    }

    // ============================ 运行 ============================

    public static RunResult run(String userCode, boolean injectPreamble, LaunchConfig cfg) {
        return run(userCode, injectPreamble, cfg, false);
    }

    /**
     * @param strictBounds 严格模式：越界<b>读</b>也中止（DESIGN §10.2 的开关，默认关）
     */
    public static RunResult run(String userCode, boolean injectPreamble, LaunchConfig cfg,
                                boolean strictBounds) {
        TraceRecorder recorder = new TraceRecorder();
        CompileResult compiled;
        try {
            compiled = compile(userCode, injectPreamble);
        } catch (DsvizError e) {
            return new RunResult(List.of(), e, false, null, 0, "", null,
                    injectPreamble ? PREAMBLE_LINES : 0);
        }

        Interpreter interp = new Interpreter(new Budget(), recorder, PREAMBLE);
        interp.strictBounds = strictBounds;
        if (cfg != null && cfg.viewLayout != null) {
            try {
                interp.configureView(com.dsviz.core.event.Event.Layout.valueOf(
                        cfg.viewLayout.trim().toUpperCase()), cfg.viewRoot);
            } catch (IllegalArgumentException ignore) {
                // 写错的布局名就当没写，自动推断
            }
        }
        interp.init(compiled.checked());

        String entry = null;
        try {
            entry = pickEntry(compiled.checked(), cfg);
            List<Interpreter.Arg> args = buildArgs(interp, compiled.checked(), entry, cfg);
            interp.invoke(entry, args);
        } catch (DsvizError e) {
            interp.reportError(e);
            return finish(recorder, e, entry, injectPreamble);
        } catch (StackOverflowError so) {
            DsvizError e = DsvizError.runtime(0, 0,
                    "递归太深，解释器自身栈溢出（已中止）", "减少递归深度或检查 base case。");
            interp.reportError(e);
            return finish(recorder, e, entry, injectPreamble);
        } catch (RuntimeException e) {
            DsvizError err = DsvizError.runtime(0, 0,
                    "解释器内部错误：" + e.getClass().getSimpleName() + " " + e.getMessage(),
                    "这是引擎缺陷，请把这段代码与错误信息反馈给开发者。");
            interp.reportError(err);
            return finish(recorder, err, entry, injectPreamble);
        }
        return finish(recorder, null, entry, injectPreamble);
    }

    /** 加载内置示例（`samples/<name>.c` + `<name>.json`）。 */
    public static RunResult runSample(String name, boolean injectPreamble) {
        String code = resource("/samples/" + name + ".c");
        String json = resource("/samples/" + name + ".json");
        LaunchConfig cfg = LaunchConfig.parse(json);
        return run(code, injectPreamble, cfg);
    }

    private static RunResult finish(TraceRecorder recorder, DsvizError error, String entry,
                                    boolean injectPreamble) {
        StringBuilder stdout = new StringBuilder();
        for (Event e : recorder.events()) {
            String out = e.output();
            if (out != null && !out.isEmpty()) {
                stdout.append(out);
            }
        }
        return new RunResult(recorder.events(), error, recorder.truncated(),
                recorder.truncationNote(), recorder.deduped(), stdout.toString(), entry,
                injectPreamble ? PREAMBLE_LINES : 0);
    }

    // ============================ 入口与实参 ============================

    private static String pickEntry(TypeChecker.Checked checked, LaunchConfig cfg) {
        Ast.FuncDecl mainFn = checked.funcs().get("main");
        if (mainFn != null && mainFn.isDefinition()) {
            return "main";   // 规则：有 main 就用 main，不需要启动配置
        }
        if (cfg != null && cfg.entry != null && !cfg.entry.isBlank()) {
            if (!checked.funcs().containsKey(cfg.entry)) {
                throw DsvizError.compile(0, 0,
                        "启动配置里的入口函数 '" + cfg.entry + "' 在代码里不存在",
                        "可用的函数：" + String.join(", ", checked.funcs().keySet()) + "。");
            }
            return cfg.entry;
        }
        throw DsvizError.compile(0, 0,
                "这段代码没有 main，也没有提供启动配置",
                "两种办法：① 写一个 main；② 在启动器面板里选择要调用的函数并填实参。");
    }

    private static List<Interpreter.Arg> buildArgs(Interpreter interp, TypeChecker.Checked checked,
                                                   String entry, LaunchConfig cfg) {
        Ast.FuncDecl f = checked.funcs().get(entry);
        if (f == null) {
            throw DsvizError.compile(0, 0, "找不到入口函数 '" + entry + "'", null);
        }
        List<Interpreter.Arg> out = new ArrayList<>();
        for (Ast.Param p : f.params) {
            JsonNode node = cfg == null ? null : cfg.arg(p.name);
            if (p.isRef) {
                out.add(Interpreter.Arg.ref(buildObjectArg(interp, p.type, node, p.name)));
            } else {
                out.add(Interpreter.Arg.of(buildValueArg(interp, p.type, node, p.name)));
            }
        }
        return out;
    }

    /** 引用形参：必须在堆上造出真实对象，返回它的左值（别名绑定）。 */
    /** 引用形参：必须在堆上造出真实对象/单元，返回它的左值（别名绑定）。 */
    private static LValue buildObjectArg(Interpreter interp, CType type, JsonNode node, String name) {
        com.dsviz.core.runtime.Value v = InitBuilder.build(interp, type, node, name);
        if (type instanceof CType.Struct || type instanceof CType.Arr) {
            return new LValue.Cell(interp.mem(), v.asInt(), type);
        }
        LValue cell = interp.allocateHeapObject(type, "init:" + name);
        cell.set(v);
        return cell;
    }

    private static com.dsviz.core.runtime.Value buildValueArg(Interpreter interp, CType type,
                                                               JsonNode node, String name) {
        return InitBuilder.build(interp, type, node, name);
    }

    private static String loadPreamble() {
        return resource("/preamble.c");
    }

    public static String resource(String path) {
        try (InputStream in = Driver.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("资源缺失：" + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读资源失败：" + path, e);
        }
    }

    private static int lineCount(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }
}
