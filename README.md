# DSViz — 数据结构虚拟实验演示平台

> **粘贴严蔚敏教材原样 C 代码 → 自研解释器真实执行 → 视图同步可视化**
>
> 课程设计题目 5（虚拟实验演示程序）。**P3：六种视图（含条形图）+ 43 个示例**。

---


## 1. 现在能做什么（P3 范围）

- 左侧：RichTextFX 代码编辑器（行号 / 语法高亮 / **当前执行行高亮** / 错误行标红）+ 可折叠的「预置头 / 启动器 / 程序输出」
- 右侧三块画布（P2 新增，**已取代 P1 的事件表格**）：
  1. **逻辑结构视图**：`LIST` / `VLIST` / `TREE` / `GRAPH` / `GRID` / **`BARS`** 六种布局；结点状态色（active 红 / swap 深红 / done 绿）、指针箭头、`i`/`j`/`pivot`/`min` 游标标记
  2. **物理存储视图**：块起始地址、**每格地址**、块间「空闲」字节数、指针箭头、状态色（五项缺一不可）
  3. **调用栈视图**：帧逐层压入/弹出、当前帧高亮、递归深度；**帧多了自动滚动，不裁帧**
- 底部播放条：首 / 上一步 / 播放 / 下一步 / 尾 / 拖动定位；`printf` 输出随帧回退
- **43 个示例**（44 个 `.c` 文件）——示例清单见下表：

| 分组 | 示例 |
|---|---|
| 线性表（9） | `seqlist-insert` `seqlist-delete` `singly-build`（尾插）`singly-build-head`（头插）`singly-insert` `singly-delete` `circular` `double-insert` `static-list` |
| 栈队列（3） | `seqstack` `cirqueue` `linkqueue` |
| 数组与矩阵（4） | `matrix2d` `symmatrix` `sparse` `sparse-transpose`（教材 `num[]`/`cpot[]` 快速转置） |
| 树（9） | `bitree-preorder` `bitree-inorder` `bitree-postorder` `bitree-level` `bitree-visit`（函数指针 `visit`）`threaded` `trilist` `seqtree` `huffman`（建树 + 编码 `HC[]`） |
| 图（4） | `mgraph-dfs` `mgraph-bfs` `algraph-dfs` `algraph-bfs` |
| 查找 · 排序（10） | `seq-search`（带监视哨）`hash-linear`（线性探测）`hash-chain`（链地址）`sort-insert` `sort-bininsert` `sort-bubble` `sort-quick` `sort-select` `sort-heap` `sort-merge` |
| 二叉排序树 · 平衡树（4） | `bst-create` `bst-search` `bst-delete`（叶子/单孩子/双孩子三况）`avl-rotate`（LL/RR/LR/RL 四种真实旋转） |
| 递归（1） | `recursion-fact` |

> 示例的**算法结果**有独立断言（`SampleSemanticsTest` + `SortSearchSemanticsTest`）：
> 头插必须逆序、转置必须真的把 `(i,j)` 换成 `(j,i)`、哈夫曼编码必须两两不互为前缀、函数指针遍历必须与直接递归一致、
> 7 种排序必须有序且是同一多重集、快排分区不变量、BST 删除后仍中序递增、AVL 四种旋转后树高 3→2、
> 哈希探测次数与手算一致、**条形图里"已就位"（绿）不得提前标绿**。

**P3 之后的遗留**：图算法专用面板（Prim/Dijkstra/拓扑/关键路径）、有向图标志、便携版打包 —— 归 P4–P5。

### 诊断开关（排查用，不影响正常使用）

| 参数 | 作用 |
|---|---|
| `--sample=<name>` | 启动时直接载入某个示例（截图取证用） |
| `--perf` | 把所有帧各渲染一遍，耗时统计写到 `target/perf.txt` |
| `--freeze-probe` | 界面级验证「死循环时 UI 不冻结」，写 `target/freeze.txt` |
| `--dump` | 三块画布的布局尺寸写到 `target/layout-dump.txt` |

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
