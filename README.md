# DSViz — 数据结构虚拟实验演示平台

> **粘贴严蔚敏教材原样 C 代码 → 自研解释器真实执行 → 视图同步可视化**
>
> 课程设计题目 5（虚拟实验演示程序）。P1 阶段：引擎骨架 + 编辑器 + 双层检查。

---

## 1. 现在能做什么（P1 范围）

- 打开应用 → 左侧代码编辑器（行号 / 语法高亮 / 当前行高亮 / 错误行标红）
- 点「运行」→ 引擎解析并执行代码 → 右侧「事件」面板逐帧列出
  `seq / 行:列 / 类型 / 说明`
- 底部「程序输出」面板显示 `printf` 结果，且**随帧回退**
- 播放条：首帧 / 上一步 / 下一步 / 末帧 / 速度 / 拖动定位
- 三种运行入口：
  1. **有 `main`**：直接执行 `main`
  2. **无 `main` + 启动配置**：按 `<name>.json` 指定 `entry` / `args` / 初始结构
  3. **无 `main` + 无配置**：弹出启动器面板，手填 `entry` 与 `args` JSON

**P1 不做**：四视图（逻辑结构 / 物理存储 / 调用栈画布）——那是 P2。当前只有「事件调试面板」，它会在 P2 被取代（代码里已标 `TODO(P2)`）。

---

## 2. 构建与运行

```powershell
# 编译 + 测试 + 打 fat jar（产物在 target/dist/DSViz.jar）
mvn -B clean package

# 开发期直接跑（需要 JDK 21）
D:\Environment\java\current\bin\java.exe -jar target\dist\DSViz.jar

# 或
mvn -B javafx:run
```

打包便携版（P1 不要求跑通，脚本已就位，P5 使用）：

```powershell
powershell -ExecutionPolicy Bypass -File .\build-portable.ps1
# 产物：dist\DSViz\DSViz.exe（自带 JRE，目标机无需安装 JDK）
```

### 环境要求

| 项 | 版本 | 说明 |
|---|---|---|
| JDK | 21（Temurin 21.0.13 已验证） | `D:\Environment\java\current` |
| Maven | 3.9.9 | `D:\Environment\tools\maven\current` |
| JavaFX | 21.0.12 | 由 Maven 依赖拉取（`-win` 原生包） |
| RichTextFX | 0.11.2 | 代码编辑器 |

---

## 3. 目录结构

```
DataStructures/
├── legacy/                     # 旧 Web 版（基线，逐字节保留，不参与构建）
├── src/main/java/com/dsviz/
│   ├── Launcher.java           # fat jar 入口（不继承 Application）
│   ├── MainApp.java            # JavaFX 应用
│   ├── core/
│   │   ├── lexer/              # Token / TokenKind / Lexer / MacroExpander
│   │   ├── parser/             # Parser + ast/Ast.java
│   │   ├── type/                # CType / StructDef / TypeChecker
│   │   ├── runtime/            # Value / Mem / Allocator / Env / Interpreter / Builtins
│   │   ├── event/              # Event / EventSink / TraceRecorder
│   │   ├── check/              # Budget / Diagnostic / DsvizError
│   │   └── driver/             # LaunchConfig / Driver / SampleLoader
│   └── ui/                     # 主窗口 / 编辑器 / 事件面板 / 播放器 / 启动器
├── src/main/resources/
│   ├── app.manifest            # DPI aware
│   ├── preamble.c              # 教材预置头（可见可关）
│   └── samples/*.c + *.json    # P1 放 3 组示例
└── src/test/java/...           # 9 项测试（见 PROJECT.md）
```

---

## 4. 示例配置格式

`<name>.c`（教材原文，零改动）+ `<name>.json`（启动配置）：

```json
{
  "entry": "ListInsert",
  "args": {
    "L": { "init": "seq", "params": { "elem": ["a","b","c","d","e"], "length": 5 } },
    "i": 3,
    "e": "x"
  }
}
```

`init` 的取值见 `PROJECT.md` §5；初始结构由引擎通过 `Allocator` 在模拟堆上**真实分配**（不是伪造快照）。

---

## 5. 许可

MIT，见 `LICENSE`。作者 `AUTHORS`。
