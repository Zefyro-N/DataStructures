# 构序 StructView — 数据结构虚拟实验演示平台

> **粘贴严蔚敏教材原样 C 代码 → 自研解释器真实执行 → 视图同步可视化**
>
> 课程设计题目 5（虚拟实验演示程序）。**P4：六种视图 + 52 个示例（含 6 个图算法）+ 真实课程代码可直接粘进来跑**。

---


## 1. 现在能做什么（P4 范围）

- 左侧：RichTextFX 代码编辑器（行号 / 语法高亮 / **当前执行行高亮** / 错误行标红）+ 可折叠的「预置头 / 启动器 / 程序输出」
- 右侧三块画布（P2 新增，**已取代 P1 的事件表格**）：
  1. **逻辑结构视图**：`LIST` / `VLIST` / `TREE` / `GRAPH` / `GRID` / **`BARS`** 六种布局；结点状态色（active 红 / swap 深红 / done 绿）、指针箭头、`i`/`j`/`pivot`/`min` 游标标记
  2. **物理存储视图**：块起始地址、**每格地址**、块间「空闲」字节数、指针箭头、状态色（五项缺一不可）
  3. **调用栈视图**：帧逐层压入/弹出、当前帧高亮、递归深度；**帧多了自动滚动，不裁帧**
- 底部播放条：首 / 上一步 / 播放 / 下一步 / 尾 / 拖动定位；`printf` 输出随帧回退
- **55 个示例**（56 个 `.c` 文件）——示例清单见下表：

| 分组 | 示例 |
|---|---|
| 线性表（9） | `seqlist-insert` `seqlist-delete` `singly-build`（尾插）`singly-build-head`（头插）`singly-insert` `singly-delete` `circular` `double-insert` `static-list` |
| 栈队列（3） | `seqstack` `cirqueue` `linkqueue` |
| 数组与矩阵（4） | `matrix2d` `symmatrix` `sparse` `sparse-transpose`（教材 `num[]`/`cpot[]` 快速转置） |
| 树（9） | `bitree-preorder` `bitree-inorder` `bitree-postorder` `bitree-level` `bitree-visit`（函数指针 `visit`）`threaded` `trilist` `seqtree` `huffman`（建树 + 编码 `HC[]`） |
| 图（4） | `mgraph-dfs` `mgraph-bfs` `algraph-dfs` `algraph-bfs` |
| 图算法（7） | `graph-prim`（`closedge[]`）`graph-kruskal`（边集数组 + 并查集）`graph-dijkstra`（`dist[]`/`path[]`）`graph-floyd`（`D` 矩阵）`graph-topo`（入度表）`graph-topo-cycle`（有环反例）`graph-critical`（`ve[]`/`vl[]`） |
| 查找 · 排序（10） | `seq-search`（带监视哨）`hash-linear`（线性探测）`hash-chain`（链地址）`sort-insert` `sort-bininsert` `sort-bubble` `sort-quick` `sort-select` `sort-heap` `sort-merge` |
| 二叉排序树 · 平衡树（4） | `bst-create` `bst-search` `bst-delete`（叶子/单孩子/双孩子三况）`avl-rotate`（LL/RR/LR/RL 四种真实旋转） |
| 真实作业样板（2） | `sort-demo-interactive`（Owner 本人作业：随机数据 + 菜单式 `scanf` + 六种排序 + 两种查找 + `%3d` 对齐）`getchar-echo`（`getchar`/`putchar` 逐字符回显） |
| 递归（1） | `recursion-fact` |

> 示例的**算法结果**有独立断言（`SampleSemanticsTest` + `SortSearchSemanticsTest`）：
> 头插必须逆序、转置必须真的把 `(i,j)` 换成 `(j,i)`、哈夫曼编码必须两两不互为前缀、函数指针遍历必须与直接递归一致、
> 7 种排序必须有序且是同一多重集、快排分区不变量、BST 删除后仍中序递增、AVL 四种旋转后树高 3→2、
> 哈希探测次数与手算一致、**条形图里"已就位"（绿）不得提前标绿**。

**P3 之后的遗留**：图算法专用面板（Prim/Dijkstra/拓扑/关键路径）、有向图标志、便携版打包 —— 归 P4–P5。

### 教学子集 v2（TASK-0005）：学生真正会写的东西

| 能力 | 说明 |
|---|---|
| **输入** | `scanf("%d %c %s %f")`。两种模式：**交互**（执行到 scanf 时界面出现输入条，填值回车继续，可点「中止」）与**预填**（`.json` 里 `"input": ["1","42"]` 或 `"inputText": "1 42"`，按序消费，用完了会明确报"第 N 行还要输入 %d，预填数据已用完"） |
| **随机与时间** | `rand()` / `srand(x)` / `time(NULL)`。**默认种子 1，`time` 是运行内恒定值**，所以同一示例演示两遍必然一模一样（教师第二遍讲不能变成另一组数）。与 gcc 的 rand 不同是已知差异，差分测试排除含 rand 的用例 |
| **格式** | `printf`：`%[flags][width][.prec]conv`，flags 支持 `- + 0` 空格，conv 支持 `d i u x X o c s f e g %`；`%3d` / `%-2d` / `%05d` / `%8.3f` 全部与 **gcc 8.1.0 逐字符相同** |
| **语法** | 花括号初始化（含嵌套、短于长度）、带参宏 `#define MAX(a,b) …`、`enum`、复合赋值 `<<= >>= &= \|= ^= %=`、位运算 `<< >> & \| ^ ~`、`unsigned`、`string.h` 的 `strlen/strcpy/strcmp/strcat/memset`、`getchar/putchar` |
| **容错** | 从 Visual Studio 复制来的 **UTF-8 BOM** 自动忽略；预置头补了 `NULL` 与 `EOF` |
| **`getchar` 语义** | 从**同一条输入流**取一个字符（不跳空白）：预填模式按字符消费 `inputText`，交互模式等一行（同一条输入条、同样可中止），耗尽返回 `EOF(-1)`（设 `#define EOF (-1)`），所以 `while ((c=getchar()) != EOF)` 能正常结束。`putchar` 写进同一份程序输出 |
| **裸邻接矩阵出图** | 学生常写的 `int g[N][N]` 现在**直接画成图**（顶点 = 下标，边 = 非 0 项，权重 = 值）：方阵 + 对角线全 0 + 非 0 比例 ≥ 1/3 才算邻接矩阵；**对称 ⇒ 无向、不对称 ⇒ 有向**；`999`/`9999` 这类「不可达」哨兵会被识别并忽略（caption 里写明）；n > 12 仍画表格。`view.layout=GRID` 可切回矩阵视图 |
| **`ctype.h`** | `isdigit` `isalpha` `isspace` `isupper` `islower` `toupper` `tolower`，按 ASCII 语义，与 C 一致 |
| **部分初始化** | `int dp[4][6] = {0};` 全部清零、`int a[5] = {1}` → 1,0,0,0,0、`int m[2][3] = {{1}}` 按 C 补齐、扁平写法 `int m[2][2] = {1,2,3,4}` 按行主序填 |
| **数组省略长度** | `int a[] = {1,2,3};`（长度 = 元素个数，`sizeof` = 12）、`int m[][3] = {{1,2,3},{4,5,6}};`（外层 = 行数）、`char s[] = "abc";`（4，含 `'\0'`）。`int a[] = {}` 与 `int a[];` 都给准确报错（不再"能编译、运行时崩"） |
| **边的状态** | `Event.Edge` 带 `state`（`normal/active/done/dim`）：Kruskal 里**被选中的边绿、被拒的边灰**，Dijkstra 里**正在松弛的边红、最短路树上的边绿**。状态由引擎从 `set[]`/`dist[]`/`path[]` 推导，**不靠示例插桩** |
| **图的权重与方向** | 邻接矩阵里的数值就是**边权**（画在边中点）；矩阵**不对称即判定为有向**，箭头只画一个方向，反向边不会被 `i<j` 去重吃掉。可用 `"view": {"directed": true/false}` 覆盖 |
| **算法表格** | `dist[]` / `indegree[]` / `ve[]`-`vl[]` 这类表由示例自己写成二维数组（`int tab[2][N]`），走现有 `GRID` 布局直接看，**没有新增面板**。截图取证可用 `--view=GRID:tab` 临时切到表格 |
| **条形图自动推断** | 粘贴一段排序代码（**不需要 json、不需要 `view` 提示**）也会自动出现条形图：只要作用域里有一维 `int` 数组、且没有树/图/矩阵/链表这类更强信号。数组超过 **64** 个元素时只画前 64 个，标题注明总长 |
| **下标型二叉树** | 教材用**数组下标**表示孩子时也能出树：结构体同时含 `lchild`/`rchild`（或 `left/right/lc/rc`）且类型是 `int` ⇒ 结点 `i` 的左孩子 = `lchild[i]`、右孩子 = `rchild[i]`，`0`／`-1` 表示空，`parent == 0` 且有孩子者即根。**指针型优先**，下标型只在指针型判不出来时启用。哈夫曼 `HT[i].lchild = s1` 这种写法**一名不改**就能画出 7/13 个结点的树，caption 明示「数组下标表示」 |
| **堆上的结构体数组** | `malloc((m+1)*sizeof(HTNode))` 这种「一块内存里装 n 个结构体」按**逐元素**展开成 n 个逻辑单元（地址按 `sizeof` 递增，`HTNode[0]`…`HTNode[13]`），不再是单个 `{…}` 单元；单个结构体（n=1）不受影响 |
| **距离矩阵判表格** | 方阵 + 对角全 0 + **有单元格被反复改写**（Floyd 逐轮松弛）⇒ 自动判 `GRID` 矩阵表格，caption 写明「数值随执行逐轮变化，判定为距离矩阵，不是邻接矩阵」；写一次就不动的方阵（真邻接矩阵）仍然是图 |
| **树根的选取** | 递归遍历时形参 `T` 会遮蔽整棵树的根（`T=NULL` 只是回退到空孩子）。根按 **① 启动配置 `view.root` → ② 最外层帧里符合条件的变量 → ③ 当前帧** 依次选取，所以 `bitree-*` 遍历全程显示**整棵树**、不再闪烁；同时把**当前帧指针指向的结点标红**（`active`），能直接看到"指针走到哪" |
| **距离矩阵整段判定** | 判定是**按整段执行**做的：一旦某帧观察到"矩阵数值随执行变化"，本段之后一律按矩阵表格显示（**只切一次、不回切**）；还没观察到时先按邻接矩阵出图。所以 Floyd 不会演到一半从图突然变成表格 |
| **禁止假可视化** | 布局名对了但画的是空壳一律不许：结点数为 0 的结构不显示、`TREE` 边数必须 = 结点数 − 1、`GRAPH` 要真的连过边、被判成树/图的示例**整段至少有一帧 ≥ 2 个结点**。`SampleSemanticsTest` 之外另有 `HuffmanTreeAndViewHintsTest` 对**全部示例 + 46 份语料**逐一断言（有正反两向控制） |
| **三档判定** | 粘入/改动 500 ms 后，右下角出现角标：**① 可直接演示 / ② 需少量适配 / ③ 超出范围**（悬停看原因与改写建议）。纯静态判定（不执行代码），≤300 ms/份 |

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

### 便携版（每轮交付都附一份，双击即用，目标机不需要装 JDK）

```powershell
# 先保证 target\dist\DSViz.jar 是最新的，然后
powershell -ExecutionPolicy Bypass -File .\build-portable.ps1
# 产物：dist\StructView\StructView.exe（app-image，自带 JRE 与 JavaFX 原生库）
# 分发用的单文件包：dist\StructView-portable-<版本>-win64.zip
```

脚本内置三条硬校验：`.so` 必须为 0、`.dll` 必须 ≥ 40、`StructView.exe` 必须存在——
出现 `.so` 说明构建环境不是 Windows 原生（WSL/Linux 打的包在 Windows 上起不来）。

**当前交付的便携版**（本版实测）

| 项 | 值 |
|---|---|
| 可执行文件 | `dist\StructView\StructView.exe`（0.43 MB，随包 JRE 合计约 164 MB） |
| 单文件包 | `dist\StructView-portable-0.1.0-win64.zip`（64.6 MB） |
| 校验 | `.so = 0`、`.dll = 90` |
| 启动验证 | 已用 exe 实机启动并截图（`p7-portable.png`）：窗口标题正确、396 帧、三视图正常 |

命令行参数与 `java -jar` 完全一致（示例：`StructView.exe --sample=graph-prim --frame=120`）。

### 每轮交付固定流程（本仓库约定）

| # | 步骤 | 命令 / 产物 |
|---|---|---|
| 1 | 全量构建与测试 | `mvn -B clean verify`（测试数随时间增长，全绿才算过） |
| 2 | 打便携版 | `powershell -File .\build-portable.ps1` → `dist\StructView\StructView.exe` |
| 3 | 压单文件包 | `Compress-Archive` → `dist\StructView-portable-<版本>-win64.zip` |
| 4 | **真实启动验证** | 用 exe 启动并截图（不是"文件存在"就算过） |
| 5 | 更新文档 | `README.md`（能力/示例/便携版）与 `PROJECT.md`（设计与口径） |
| 6 | git 提交 | 一条提交说明「做了什么 + 实测数字」，工作区必须干净 |
| 7 | 汇报 | 落到 `E:\Code\AI_Chat\DataStructures\reports\` |

> `dist\` 与 `target\` 都在 `.gitignore` 里：产物可重建，不进版本库。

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

## 6. AI 助手（可选，默认关）

> **模型只做一件事：把引擎的原始报错翻成学生看得懂的话，并给出在本工具里可行的改法。**
> 它**不参与执行、不产生事件、不改你的代码**；能不能演示仍由本地静态判定（三档角标）说了算。

### 6.1 怎么开

1. 工具栏点「未配置模型」→ 填 **服务地址 / 模型名 / 密钥** → 点「测试连接」确认能通 → 确定。
2. 之后运行代码一旦报错，点「问 AI」，或直接在底部「AI 助手」Tab 里点「解释这条错误」。

| 项 | 说明 |
|---|---|
| 服务地址 | 任意 OpenAI 兼容网关（云端：DeepSeek / Qwen / Kimi…；本地：Ollama 的 `http://127.0.0.1:11434/v1`）。填 `https://x.com`、`.../v1`、`.../v1/chat/completions` 都可以，工具会归一到 `{root}/v1/chat/completions` 并在对话框里实时显示"将请求：…" |
| 密钥 | **只存在本次运行的进程内存**，关闭程序即失效。也可用环境变量 `DSVIZ_AI_KEY` 提供。写盘只保存服务地址与模型名 |
| 输出格式 | 强制四段：`原因：` / `位置：` / `改法：` / `依据：`；提示词里内置了完整的**能力清单**（支持什么、不支持什么）与 6 个少样本，抑制"编造本工具能力" |
| 失败时 | 分类显示（连不上 / 超时 / 密钥无效 / 地址或模型不存在 / 限流 / 服务端出错 / 返回无法解析），并明确提示**这只影响 AI 解释，编辑器、运行、四视图、播放照常可用** |

### 6.2 隐私与边界

- 只有你**点**「解释这条错误」才会发网络请求；请求内容 = 你的代码全文 + 引擎原始报错 + 出错行列（发送前对话框里写明将发到哪个 host）。
- 不落盘你的代码；密钥不进 git、不进日志、不进异常栈（打码形式 `sk-a****234`）。
- 模型**永远不输出**事件、动画步骤、内存状态；它只输出文本说明。

### 6.3 诊断开关（排查/验收用）

| 参数 | 作用 |
|---|---|
| `--ai-dump` | 把将要发送的请求 JSON 写到 `target/ai-request.json` 且不发送（可直接看提示词全文） |
| `--ai-mock=<port>` | 起本地 mock 服务，可用密钥前缀模拟 401/404/500/慢响应，便于无 key 验收 |
| `--ai-config=<url>` `--ai-model=<name>` | 临时指定地址与模型（不写盘） |

## 8. 界面布局（三列骨架，TASK-0015 B1）

```
┌ 工具栏 40px：示例▾ ▶运行 检查 [①可直接演示] ⚙诊断▾ ····· ◀ 面板▾ ⚙设置 ┐
├ 代码 720px（可折叠 44px 图标条）┬ 逻辑结构 ────────────┬ 调用栈 180px ┤
│  教材预置头 / 启动器（默认收起）│（55%，可拖 35–70%）  │ main()      │
│                                ├──────────────────────┤ dfs()       │
│  编辑器（行号/高亮/当前行/错误）│ 物理存储（45%）      │ …（可折叠） │
├────────────────────────────────┴──────────────────────┴─────────────┤
│ 底部三态：展开 220 / 紧凑 108 / 折叠 44（右下角 ▾ 循环切换）          │
└──────────────────────────────────────────────────────────────────────┘
```

| 项 | 说明 |
|---|---|
| 中央可视化 | 1710×1040 下 **977px**（改前 780）——变大的来源是"右侧面板覆盖式"，它不占宽度 |
| 左栏 | 720px（可拖 560–900）；`◀` 或 `▶` 折叠成 **44px** 图标条 |
| 调用栈 | 中央区右侧竖条 **180px**（1280–1600 档 150），可折叠；折叠后留 **「深 度 N」** 竖排徽标 |
| 底部三态 | 展开 220（输出 Tab + 播放 + 状态）/ 紧凑 108（1 行输出）/ 折叠 44（进度条 + 帧号 + 播放） |
| **scanf 硬约束** | 折叠态下等待输入 ⇒ **自动展开到紧凑态**并让输入框取得焦点（输入条永不被折叠吞掉） |
| 响应式 | 最小窗口 **1280×800**；中央 <700 自动折叠调用栈，中央 <560 自动折叠左栏 |
| 快捷键 | `F5` 运行、`空格` 播放/暂停、`←/→` 单帧步进（焦点在输入框时不触发） |
| 诊断开关 | `--size=1710x1040`（定尺寸取证）、`--ui=left-collapsed,call-collapsed,panel-overlay,bottom-compact` （摆状态取证）、`--layout-probe`（打印三列实际像素） |

### 8.1 右侧面板三 Tab（B2）

| Tab | 内容 | 数据来源 |
|---|---|---|
| **详情** | 当前帧摘要（帧号 / 行:列 / 类型 / note / 变量数 / 块数 / 布局 / 深度）+ 变量表（名/类型/值/地址/作用域）+ 三档问题列表 | `Event` + `InputVerdict` |
| **日志** | 完整 `printf` 输出历史 + 诊断记录（三档判定、AI 校验结论，时间 + 摘要，**不含密钥**） | `Event.output` 累加 |
| **AI 助手** | 原底部 AI 面板整体迁入（解释 / 适配 / diff / 七关闸门**行为不变**） | `core/ai` |

**底部不再有 Tab 栏**：只放输出（`scanf` 输入条与播放控制不变）。

### 8.2 空间靠折叠，且自动 + 显眼

| 规则 | 行为 |
|---|---|
| 窗口 < **1360** | **自动折叠左栏**为 44px 图标条（1280 下中央主区 ≈1053） |
| 中央 < 700 | 自动折叠调用栈竖条（保留「深 度 N」徽标） |
| 快捷键 | `Ctrl+B` 折叠/展开代码栏、`Ctrl+J` 展开/紧凑/折叠底栏 |
| 状态栏 | 右侧常显 `中央 972 · 左栏展开 · 底部紧凑` |

### 8.3 设置页与持久化

- 设置页四类：**常规 / AI 助手 / 工作区布局 / 关于与帮助**（**没有演示设置**）。
- `%APPDATA%\StructView\layout.json`（几何）与 `settings.json`（常规 + AI 模块开关）**分开存**：
  调布局不重置 AI，改 AI 不重置布局；**两个文件里都没有 `apiKey` 字段**。
- 文件损坏/缺失 → **静默回落默认布局**，绝不因此打不开。

## 7. AI 代码适配（P6-b）

> **AI 只是候选人**：它把"跑不了的代码"改成"能演示的代码"，但**能不能进编辑器由我们自己的
> 编译器 / 解释器 / gcc / 断言说了算**。七关全过才出现「应用」，任何一关不过，原文一个字都不动。

### 7.1 怎么用

底部「AI 助手」Tab → 「改写为可演示代码」→（生成 + 自审两次调用）→ 弹出结果对话框：

| 区域 | 看什么 |
|---|---|
| 顶部结论 | 全部通过 / 停在哪一关（红字），以及调用次数、自审结论、`finish_reason` |
| 校验关卡 | G0–G6 逐关：✓ 通过 / ✗ 未通过 / — 跳过，每关一句人话原因 |
| 改动清单 | 模型自述的每处改动（行号、原文→改写、为什么） |
| 统一 diff | 逐行红底=删除、绿底=新增 |
| 并排对照 | 左=原文、右=改写，改动行同样红/绿底 |
| 底部 | 「放弃」（原文不动）／「应用到编辑器」（**只有七关全过才可点**） |

应用后**自动重跑三档判定**，右下角角标立刻变成「① 可直接演示」。

### 7.2 七道闸门

| 关 | 判据 | 不过会怎样 |
|---|---|---|
| **G0** | `finish_reason == stop` | 回答被截断（半份代码）直接拒绝，绝不下传 |
| **G1** | 严格 JSON，`code` 非空 | 裸文本、缺字段一律拒绝 |
| **G2** | 真编译器跑一遍（词法 → 语法 → 类型） | 显示引擎原始报错 |
| **G3** | 真解释器试运行（20 万语句 / 3 秒 / 500 层 / 4 MB 限额） | 死循环、崩栈在这里被拦住 |
| **G4** | 原代码能跑时，输出必须逐字符一致 | 算法被改会在这里现形 |
| **G5** | 与 gcc 编译运行结果比对（代码不含 rand/scanf 时） | 语义偏差在这里现形 |
| **G6** | 改动没碰 `for/while/if/switch/return`（除非 `why` 里说明是不支持的写法） | 偷改循环边界的直接拦下 |

> **①档保护**：代码本来就能直接演示时，点「改写」只会提示「无需改写」，**一个请求都不发**；
> 要改必须再点「强制优化（算法可能被改动）」，并自己承担风险。

### 7.3 已知边界

- 交互式程序（`while (scanf(...) == 1)`）在无人值守试运行里会读完预填的 20 个数后停下，这算通过（真机里 stdin 会 EOF）。
- **没有 `main` 的片段**过不了 G3（没有入口就没法演示），需要先在启动器里指定入口。
- 一次改写可能是**多次**模型调用：截断会放大预算重试、自审不通会重生成 1 轮（最多 5 次）。

## 5. 许可

MIT，见 `LICENSE`。作者 `AUTHORS`。
