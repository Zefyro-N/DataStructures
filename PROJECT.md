# PROJECT.md — 构序 StructView 项目上下文与实现约定

> 本文件记录**耐用**的项目上下文：定位、架构、硬约束、实现约定、决策与理由。
> 按 `AGENTS.md` 的约定，技术决策一旦写入这里，普通功能开发不得随意推翻。
>
> 设计依据：`E:\Code\AI_Chat\DataStructures\init\DESIGN-2026-12-08-v1.1.md`
> 任务依据：`E:\Code\AI_Chat\DataStructures\prompts\TASK-0001-engine-core-v1.0.md`

---

## 1. 项目定位

课程设计题目 5（虚拟实验演示程序）的交付物：**接受用户粘贴的教材 C 代码，真实解析、真实执行，并把执行过程逐步可视化**。

- **是什么**：教学演示桌面工具（JavaFX 21 + 便携版 exe）
- **不是什么**：不是判题系统、不是通用 C 开发环境、不是算法动画素材库
- **差异化**：支持**严蔚敏教材原样代码**粘贴执行；现有开源可视化工具全部只接受预置代码或伪代码

### 1.1 核心判断（不可动摇）

> **产品主语是「任意代码」，内置演示只是「示例代码资产」。**
> 内置示例与用户粘贴代码走**完全同一条管道**，从结构上消灭「代码是装饰」这一指控。

---

## 2. 架构（四层 + 一条契约）

```
L1 编辑层    RichTextFX CodeArea（行号 / 高亮 / 错误标红）
L2 检查层    TypeChecker（编译期）+ Budget（运行期）
L3 执行引擎  Lexer → MacroExpander → Parser → AST → TypeChecker → Interpreter
             ＋ Mem/Allocator（模拟堆）→ Event 事件流
L4 视图层    CodeView / LogicView / MemView / CallStackView（P2 起）+ Player
                       ▲
              Event 事件协议（唯一跨层契约）
```

**分层铁律**：`ui` 只依赖 `core.event`；`core.runtime` 只依赖 `core.event`；`core.parser` 不依赖任何 UI 包。

---

## 3. 硬约束（Advisor 裁决，不得自行更改）

| # | 约束 | 值 |
|---|---|---|
| 1 | `ElemType` | **`typedef int ElemType;`（4 字节）**，不是 `char` |
| 2 | 指针宽度 | **4 字节**（32 位教学模型） |
| 3 | `char` 符号性 | **有符号** |
| 4 | 整数溢出 | **32 位回绕，不报错** |
| 5 | 结构体对齐 | 自然对齐；`sizeof` = 最大成员对齐数的整数倍 |
| 6 | 函数指针 | **仅窄支持**：形参 `T (*)(...)` + 实参为顶层函数名 + **全局**函数指针变量 |
| 7 | 入口 | **`main` 优先；无 `main` 用启动器配置** |
| 8 | `Event.output` | 只放**本帧增量**；回放按帧累加 |
| 9 | `Event.vars` | **必须含全局变量**，用 `scope` 区分 |
| 10 | 越界 | **读→标红继续 / 写→中止**；严格模式开关默认关 |
| 11 | `#include` | 白名单（stdio/stdlib/string/math）**静默忽略**，其余报错 |

---

## 4. `sizeof` 推导表（答辩用，必须与实现一致）

| 结构体 | 字段与大小 | `sizeof` |
|---|---|---|
| `SqList`（MAXSIZE=20） | `ElemType elem[20]`(80) + `int length`(4) | **84** |
| `LNode` | `ElemType data`(4) + `LNode *next`(4) | **8** |
| `DuLNode` | `*prior`(4) + `data`(4) + `*next`(4) | **12** |
| `BiTNode` | `data`(4) + `*lchild`(4) + `*rchild`(4) | **12** |
| `TriTNode` | `data`(4) + `*lchild`(4) + `*rchild`(4) + `*parent`(4) | **16** |
| 对齐陷阱 | `struct { char c; int i; }` | **8**（1 + 3 padding + 4） |

> ⚠️ 「12 字节/结点」**特指二叉链表 `BiTNode`**；单链表 `LNode` 是 **8 字节**。示例注释不得混用。

---

## 5. 实现约定（7 条，写死）

| # | 约定 | 取值与说明 |
|---|---|---|
| 1 | 指针宽度 | 4 字节 |
| 2 | `char` 符号性 | 有符号（与 MSVC / x86 gcc 一致，便于 gcc 差分测试） |
| 3 | 整数溢出 | 按 32 位回绕，**不报错**（C 的真实语义；报错会让「教材代码原样可跑」变成假话） |
| 4 | 结构体对齐 | 自然对齐：字段按声明顺序、偏移向上对齐到自身对齐数；结构体总大小为最大对齐数的整数倍 |
| 5 | 堆分配策略 | **首次适配 + 8 字节对齐 + 基址 `0x0F80` + 固定种子**。实现：`Allocator` 维护已分配块表与空闲表；新块起始地址 = 当前 `nextAddr` 向上对齐 8 后 + 确定性 PRNG 产生的小间隙（0/8/16/24 字节，种子固定），因此同一程序每次运行的地址序列完全一致，且相邻结点之间会留下真实空隙（物理存储视图要画「空闲」）。`free(p)` 回收后进入空闲表，下一次同尺寸 `malloc` 首次适配复用 |
| 6 | 事件去重策略 | 与上一帧相比 `line/col/kind/blocks/vars/output` 全同 → 合并为一帧并记 `repeat=N`，播放器一步跳过；上限 20,000 帧（超出停止录制并提示）、单帧 `blocks` ≤ 200（超出折叠）、录制总量 ≤ 64 MB |
| 7 | 启动配置格式 | 见 §6（完整 schema + 实例） |

### 5.1 其他已定事项（本项目内部决策）

| 项 | 决策 | 理由 |
|---|---|---|
| 启动配置 JSON 解析 | **Jackson 2.17.2**（本地仓库已有） | 手写 JSON 解析要多写 ~200 行且易错；Jackson 是成熟依赖，且本机已缓存、无联网风险 |
| 预置头在界面上的呈现 | 编辑器**只显示用户代码**；编辑器上方有一个可折叠的只读「预置头」区（等宽字体 + 灰底）+ 一个「注入教材预置头」复选框（默认勾选） | 满足 §9 的四条要求（可见 / 可关 / 不静默 / 行列号不偏移）。不把预置头塞进 CodeArea，是因为 RichTextFX 不支持「局部只读」，塞进去会让用户误编辑预置头、也会让行号与真实的用户行号不一致 |
| 启动器面板（P1 形态） | `entry` 下拉框（列出 TU 中所有函数）+ `args` JSON 文本域（可编辑）+ 「运行」按钮；示例加载时自动填好 | P1 只要求「能跑通 ListInsert 链路」；按参数类型生成专属表单控件（`SqList` 之类别）留到 P2，避免 P1 横生 UI 复杂度 |
| 窄函数指针的实现 | `FuncType` 作为一种 `CType`；形参存「函数引用」值（函数名 + 签名）；调用 `name(args)` 时若被调对象是函数引用则分派到真实函数。**只允许**全局变量持有函数引用与「顶层函数名作为实参」，其余一律在 TypeChecker 阶段报「本工具不支持 X」 | 教材 6.4 / 7.4.1 的写法能用，实现面控制在 ~150 行 |
| 引擎线程模型 | 引擎跑在 **JavaFX `Task` 的后台线程**；事件先在后台收齐（`TraceRecorder`），完成后再回到 UI 线程渲染 | 保证验收 #6「`while(1);` 3 秒内中止且 UI 未冻结」；同时避免边执行边刷 UI 的并发复杂度 |

---

## 6. 启动配置 schema

```jsonc
{
  "entry": "ListInsert",        // 必填：要调用的函数名（必须在用户代码里存在）
  "args": {                     // 必填：实参表，按函数形参顺序名称匹配
    "L": {                      // 结构体形参 -> 由引擎构造真实堆对象
      "init": "seq",            // 见下表
      "params": { "elem": ["a","b","c","d","e"], "length": 5 }
    },
    "i": 3,                     // 标量形参 -> 直接给字面值
    "e": "x"                    // 字符/整型形参 -> 字符串按 ElemType 语义解释（int 取首字符的码值）
  }
}
```

`init` 取值（P1）：

| `init` | 目标类型 | `params` |
|---|---|---|
| `seq` | `SqList` | `elem`: 元素数组；`length`: 表长（可省，默认取 `elem.length`） |
| `int` | 整型 | `value`: 整数 |
| `array` | 一维数组 | `elem`: 元素数组 |

**约束**：`.c` 示例文件必须是教材原文，**不得**为启动器插入桩函数或专用宏。

---

## 7. 测试清单（P1 交付物）

| # | 测试 | 判据 |
|---|---|---|
| 1 | golden AST | 3~5 个固定输入 → AST 规范化文本 → `src/test/resources/ast/*.golden` |
| 2 | golden trace | `ListInsert` 示例 → 事件序列快照 → 断言关键帧 |
| 3 | 引用参数左值 | 返回后调用者的 `L.length` 真的变了（别名而非拷贝） |
| 4 | 求值顺序 | `*S.top++ = e` 与 `e = *--S.top` 各一条断言 |
| 5 | 边界断言 | `while(1);` ≤3 秒 / 越界读继续 / 越界写中止 / `NULL->next` / 递归 600 层 / `malloc` 超 4MB |
| 6 | `sizeof` 对照 | `SqList`=84、`LNode`=8、`BiTNode`=12、`TriTNode`=16、`struct{char;int}`=8 |
| 7 | gcc 差分 | ≥2 个只打印数据值的程序：解释器 stdout == gcc stdout |
| 8 | 事件上限 | >20,000 帧的场景 → 截断 + 提示 |
| 9 | 输出回退 | 跳到第 1 帧时输出区只剩第 1 帧应有的内容 |

---

## 8. P1 明确不做（P2–P5）

四视图画布（LogicView / MemView / CallStackView）、42 个示例、排序条形图、图算法、便携版实机验证、报告素材。
**当前的事件调试面板是临时设施**，代码里以 `TODO(P2)` 标注，不得为它做过度设计。

---

## 9. 变更记录

| 日期 | 变更 |
|---|---|
| 2026-12-08 | 建立：git 基线（legacy 归档）、Maven 工程骨架、硬约束与实现约定落定 |
| 2026-12-08 | **P2**：四视图接入（LogicView / MemView / CallStackView，删除事件面板）；技术债 #5（数组展开）与 #2（frames[0] 行号）修复；26 个示例；四条诊断开关 |

---

## 10. P2 视图设计

### 10.1 `Event.Logic`：逻辑结构由引擎提供

「哪两个结点有边」是程序数据的事实，不是渲染细节。引擎手里有类型 + 指针值，能安全推导；
若让视图用启发式去猜，邻接表 / 线索树必然猜错。因此 `Event` 多了一个 `logic` 字段：

```java
record Logic(Layout layout, List<Node> nodes, List<Edge> edges,
             List<Mark> marks, String caption) {}
record Node(String id, String label, String sub, String state) {}
record Edge(String from, String to, String kind, String label) {}
record Mark(String id, String text, String side) {}
```

布局：`LIST / VLIST / TREE / GRAPH / GRID / NONE`；边 kind：`next/prior/lchild/rchild/thread/link/graph`。
视图仍**只依赖 `core.event`**（不 import parser/runtime/type）。

### 10.2 推导规则（`core/runtime/LogicBuilder`）

| 识别 | 布局 | 说明 |
|---|---|---|
| 结构体含 `lchild/rchild` | TREE | 根 = 该变量；`ltag/rtag==1` 的边画成虚线线索 |
| 结构体含 `next` | LIST | 顺 `next` 链走；被指针变量指向的结点高亮为 active |
| 结构体含 `vexs` + `arcs` | GRAPH | `arcs[i][j]==1 && i<j` 去重；`visited[]` 为真 → done |
| 结构体含 `vertices`（元素含 `firstarc`） | GRAPH | 顺边链读 `adjvex`，按 `i<j` 去重 |
| 二维数组 / 结构体里的二维数组字段 | GRID | 按行主序铺表，标签 `[i][j]` |
| 结构体含 `elem[]/data[]` + `length/top` | LIST / VLIST | 只显示前 n 个有效元素 |
| 都不匹配 | NONE | 不画，并提示 |

启动配置可用 `"view": {"layout":"TREE","root":"T"}` 显式覆盖。

### 10.3 `MemView` 的两种绘制模式

| 模式 | 条件 | 表现 |
|---|---|---|
| 完整 | 块 ≤ 40 格 | 每格显示「字段名 / 值 / **该格地址**」，下面跟块地址与 size |
| 紧凑 | 块 > 40 格 | 画成 15×13 小方块（否则 20×20 邻接矩阵会把画布撑爆）；数值由 LogicView 的 GRID 呈现 |

两种模式都**不折叠事件数据**：`blocks[].cells` 始终逐格展开（技术债 #5 的修法在引擎侧，不在视图侧）。

### 10.4 性能口径

单帧渲染平均 0.4~1.0 ms、最大 1.3 ms（阈值 16 ms），因此**没有**改「全量快照 → 差量」
（技术债 #1 按 TASK-0002 §四 保留）。
| 2026-12-09 | **P2 补丁（TASK-0003）**：补头插法 / 快速转置 / 哈夫曼编码三个「有文件无算法」的示例；新增函数指针示例；示例语义断言 7 条；语法补齐逗号表达式（教材 `for (p = HT+1, i = 1; ...)` 必需）；函数指针实参在 `Cell` 往返中丢失名字的问题修复；malloc 堆块按强转补真实类型（内存视图才能展开结点的 data/next）；跨区域空隙改标「— 区域分隔 —」；树结点按「所属帧已返回」着色 done |

---

## 11. 教材写法与引擎能力的边界（TASK-0003 记录）

替换/补强三个「文件在、算法不在」的示例后，教材第 2 版里的四类写法都需要引擎真支持。边界如下：

| 教材写法 | 引擎支持 | 备注 |
|---|---|---|
| `for (p = HT + 1, i = 1; i <= n; ++i, ++p, ++w)` | ✅ 逗号表达式（`Ast.Comma`） | 只在 for 头启用；`for (;;)` 与空 init 也支持 |
| `Status (*visit)(ElemType e)` + 实参传函数名 | ✅ 窄支持 | 函数名作为实参、`visit(...)` 调用；局部函数指针变量仍不支持 |
| `HC = (HuffmanCode)malloc(...)`、`HC[i][k]` | ✅ `char **` + `%s` | 函数指针名靠 `Mem.funcNameAt` 旁挂记录，内存里仍只有 4 字节 |
| `strcpy(HC[i], &cd[start])` | ❌ 无 string.h | 本工具只内置 `printf/malloc/free`；哈夫曼编码改用逐字符复制并在注释里标出教材原文 |
| `scanf` | ❌ 无 stdin | 示例用赋值代替，行尾注 `// 演示用；教材为 scanf` |
| `(LNode *)malloc(sizeof(LNode))` | ✅ 且堆块按强转补类型 | 否则内存视图只能画成一个 `0x…` 单元，看不到 `data/next` |
| 2026-12-09 | **P3（TASK-0004）**：`Event.Layout.BARS` + `state="swap"`（唯一契约改动）；条形图按"读/写/位置"三路事实着色；BST 建/查/删、AVL 四旋转、顺序查找、哈希两法、7 种排序共 14 个示例（43 项批量）；补逗号表达式单测与 gcc 差分、`OK/ERROR` 收尾、三元组表 GRID；树按中序序号定位防重叠；调用栈改滚动；字段别名表 |

---

## 12. P3 三条口径（TASK-0004）

### 12.1 条形图的状态从哪来

| 状态 | 来源（全部是执行事实） |
|---|---|
| `swap`（红） | 本帧**写过**这个单元（`LValue.Cell.set` → `Mem.noteWrite`） |
| `active`（黄） | 本帧**读过**这个单元（`LValue.Cell.get` → `Mem.noteRead`），即"正在比较" |
| `done`（绿） | **已在最终位置**：`左边全部 ≤ a[k] ≤ 右边全部`（O(n) 前缀最大 / 后缀最小判定）。排序只做置换，满足这条的元素此后不可能再动 |
| `normal`（灰） | 其余 |

快照渲染时关掉痕迹记录（`Mem.setMarking(false)`），否则"画图时的读"会被误算成"程序在读"。

### 12.2 计数口径

`比较` = 执行过的比较运算次数（`Interpreter.binary` 里 `</>/<=/>=/==/!=` 计数）；`移动` = 写进数组元素的次数（`Mem.arrayWrites`）。两者都由引擎侧统计，视图只显示。

### 12.3 示例口径（Owner 2026-12-09 裁决）

不再要求与某本教材逐字一致。只要求：算法步骤正确、注释注明算法名与出处、**禁插桩/禁桩函数/禁为可视化改写算法**、数据结构与引擎能力一致。上一轮为对齐教材做的努力（`Select()`、1 基下标、`num[]`/`cpot[]`）保留不回退。
| 2026-12-09 | **教学子集 v2（TASK-0005）**：`scanf` 两种输入模式（交互可中止 / 预填可复现）、`rand/srand/time` 确定性、`printf` 全格式（与 gcc 逐字符相同）、UTF-8 BOM、`NULL`、带参宏 / `enum` / 复合赋值 / 位运算 / `unsigned` / `string.h`、三档判定 `InputVerdict` + 7 份真实语料回归；修掉**栈分配 1 字节变量会覆盖前一个变量**的老 bug |

---

## 13. 输入模型与确定性（TASK-0005）

### 13.1 三种输入源

| 实现 | 触发 | 行为 |
|---|---|---|
| `InputSource.Prefilled` | `.json` 里的 `input` / `inputText` | 按序消费；用完了报"第 N 行：程序还需要输入（%d），但预填数据已用完" |
| `InputSource.Interactive` | 界面上没有预填数据（或 `--interactive`） | 引擎线程阻塞在 `next()`，UI 显示输入条；点「中止」→ `abort()` → 引擎抛 `已中止` 干净退出 |
| `InputSource.None` | 单测/命令行没给输入 | 直接报清楚"没给输入、怎么给" |

每次读入发一帧（`Kind.SYSCALL`，`note` = `读入 x = 3`），时间轴上能看见"程序在等我"。

### 13.2 确定性

- `rand()` 用 `java.util.Random`，**默认种子 1**；`srand(x)` 换种子。
- `time(NULL)` 返回运行内恒定值 `1000000000`（**不读真实时钟**）。
- 因此"同代码 + 同输入"两次运行的事件序列逐帧相同（`TeachingSubsetTest.deterministicRuns` 守着）。
- 与 gcc 的 `rand` 序列不同属**已知且接受**的差异：差分测试排除含 rand 的用例，绝不伪造 C 库行为。

### 13.3 三档判定

`InputVerdict.judge(code)` 的顺序：**先嗅探**（`CodeSniffer`：C++ / 文件 IO / new-delete / nullptr）→ **再真编译**（词法 → 语法 → 类型检查）。
- 编译通过 ⇒ ①
- 嗅探命中且"真的越界"（class/cout/file IO）⇒ ③，文案点名 C++
- 其余（new/delete、语法错、类型错）⇒ ②，带行号与改写建议

语料在 `src/test/resources/corpus/`（7 份，只读，含 BOM），期望档位写在 `CorpusTest`。

---

## 14. 条形图自动推断与输入流模型（TASK-0006）

### 14.1 推断顺序（宁可 NONE，也不画错）

`LogicBuilder.doBuild()` 的顺序是**强信号优先**：`view` 提示 → TREE → GRAPH → GRID（含三元组表）→ LIST/VLIST
→ **BARS（兜底之前）** → blockList。只有前面全部落空、且作用域里有一维 `int` 数组时才画柱子，
所以树/图/矩阵/链表永远不会被误判成条形图（`BarsInferenceTest.noLayoutRegression` 对 36 个示例逐个钉住）。

数组选择复用 `findIntArray`：本帧被写过 > 长度更大 > 声明顺序（确定，不依赖哈希顺序）。
长度 > 64 只画前 64 根，caption 写 `共 n=<总长>`。

### 14.2 输入是一条字符流，不是"记号队列"

`InputSource` 的统一模型：一跳过前导空白取**记号**（`%d %s`），一取**一个字符**（`%c`、`getchar`）。
两者共用同一个游标，所以 `scanf("%d"); getchar(); scanf("%c");` 与 C 一致。

> 早期版本里 `getchar` 自己把整个记号队列吞掉，导致 `ex4-graph` 的 `scanf("%d %d") → getchar() → scanf("%c")`
> 从第二个顶点起就读不到数据。这是"看起来能跑、其实语义假"的典型，已按字符流重做。

### 14.3 视图不能留残影

新一轮运行开始时先 `player.load(List.of())` 再动滑块（滑块监听器会触发重绘，顺序反了就会把旧帧画回去），
然后三块画布显示「运行中…」占位。等待输入期间把**已产生的帧**渲染出来（`InputSource.Interactive.partialFrames`），
所以用户看到的是"执行到哪儿了"，不是空白也不是上一个程序。

---

## 15. 图算法与图可视化（TASK-0007）

### 15.1 三种图形态的识别

| 形态 | 判据 | 说明 |
|---|---|---|
| 邻接矩阵 | 结构体含 `vexs` + `arcs[][]` | 矩阵里的值 = **边权**（0 = 无边）；全图没有 ≠1 的权时视为无权图，不标数字 |
| 邻接表 | 结构体含 `vertices[]`（元素有 `firstarc`） | `ArcNode.weight` 存在即带权 |
| 边集数组 | 结构体含 `edges[]`（元素有 `u`/`v`/`w`） | Kruskal 的写法；每条边只存一次，不需要去重 |

### 15.2 有向 vs 无向（技术债 #3 的偿还）

判定顺序：启动配置 `"view": {"directed": …}` 优先 → 否则看矩阵/弧集**是否对称**（存在单向即判有向）。
无向图按 `i<j` 去重（一条边只画一次）；有向图**不去重**，每条弧都画并带箭头。
注意：对称性检查必须"整个矩阵填满之后再比"——边填边比会把还没读到的格子当成 0，从而把无向图误判成有向。

### 15.3 顶点着色（Kruskal 的并查集）

从示例自己的 `set[]` / `parent[]` / `uf[]`（长度 ≥ 顶点数、`int` 数组）算每个顶点的集合代表：
- 本帧被写过的那一格 → 该顶点 `active`
- 所在集合**多于一个顶点** → `done`（已并入）
- 其余 → `normal`

### 15.4 表格可视化

`dist[]` / `indegree[]` / `ve[]`-`vl[]` 一律由示例写成二维数组（`int tab[2][N]`），走现有 `GRID`：
行 = 表（第 0 行 dist，第 1 行 path…），列 = 顶点。**引擎不造数据**，只画示例自己的数组。

### 15.5 未偿还：边的状态

`Event.Edge` 只有 `from/to/kind/label`，**没有 state 分量**。所以"选中边 = done / 被拒边 = dim"
这一条无法在不改契约的前提下表达——按 TASK-0007 §三 的"停手上报"要求，本轮**没有扩契约**，
顶点着色做了，边状态留作后续的契约扩展项（需要 Owner 批准）。

---

## 16. 数组省略长度与边状态（TASK-0008 / DESIGN v1.3）

### 16.1 `int a[] = {…}` 为什么曾经是坏的

`typeSuffix()` 过去把 `int a[]` 直接退化成 `Ptr(int)`（那是**形参**该有的行为），于是变量声明
`int a[] = {1,2,3};` 的类型成了指针：`sizeof` 返回 4，`a[0]` 变成"把变量值当指针解引用"——
而变量的值正好是首元素，所以报错地址等于 1/45/5 这种数，最难自查。

现在的规则：
- 词法/语法层把 `[]` 记成 `Arr(elem, -1)`（长度待定）
- **形参**在 `parseParam` 里退化成指针（`decayUnsizedParam`）
- **变量声明**在 `inferUnsizedLength` 里按初始化器补长度：初始化列表 ⇒ 元素个数；字符串 ⇒ 长度+1
- 补不出（`{}` 空列表、`int a[];` 无初值、初值不是花括号）⇒ 准确报错，不再崩

### 16.2 `Edge.state`（Owner 批准的第二次契约变更）

`Event.Edge` 增第 5 分量 `String state`，并提供 4 参便捷构造委托到 `"normal"`，既有调用点无需改造。

| 算法 | 推导依据 | 状态 |
|---|---|---|
| Kruskal | `set[]`（并查集）+ 外层帧的循环下标 `i` | 本帧真正发生合并的那条边 `done`；两端已连通 `dim`；正在判定 `active` |
| Dijkstra | `dist[]` / `path[]` | 本帧写过 `dist[j]` 且 `path[j]==i` ⇒ `active`；`path[j]==i` ⇒ `done` |

两条都**只看数组与局部变量**：把示例里所有 `printf` 删掉，状态照旧（有单测守着）。
"真的发生合并"的判据是 `set[touched] != touched`——初始化 `set[i]=i` 也写 `set[]`，但那不是并集。

> 取外层帧的变量：`Interpreter.allVarChain()`（全局 + 所有帧，内层覆盖外层）。
> Kruskal 在 `UnionSet(ru,rv)` 里写 `set[]` 时栈顶帧是 `UnionSet`，循环下标 `i` 在外层帧里。

---

## 17. 裸邻接矩阵与 ctype / 部分初始化（TASK-0009）

### 17.1 裸二维邻接矩阵 → GRAPH

教材里邻接矩阵有两种写法：结构体（`AMGraph{vexs,arcs}`）和裸的 `int g[N][N]`。学生与 AI 生成代码
**大量用后者**，以前只画成矩阵表格，看不到图。现在 `LogicBuilder.bareMatrixGraph()` 在**结构体图之后、
GRID 之前**接住它，四条判据缺一不可：

| # | 判据 | 为什么 |
|---|---|---|
| ① | 二维 `int` 数组 | 其他类型不是邻接矩阵 |
| ② | 方阵且 n ≥ 2 | `matrix2d`（3×4）不是邻接矩阵 |
| ③ | 对角线全 0 | 邻接矩阵的定义；对角非 0 的是别的矩阵 |
| ④ | 非对角非 0 比例 ≥ 1/3 | 避免把「全 0 初始化」当图 |
| ⑤ | n ≤ 12 才出图 | 再大结点挤成一团，仍走 GRID |

方向：矩阵对称 ⇒ 无向（`i<j` 只画一次）；不对称 ⇒ 有向（保留每条弧）。

**哨兵值**：`999`/`9999`/`32767` 常被当作「不可达」。判定为哨兵的条件是
**最大值 ≥ 10× 次大值，且出现在 ≥ 1/4 的非对角单元里**（`1` 永远不算哨兵，否则 0/1 邻接矩阵会被清零）。
命中后这些格子不画边，caption 写明「已忽略哨兵值 N」——不静默、不猜。

### 17.2 部分初始化的 C 语义

`{...}` 的第一项若是**标量**，其后按「最内层元素」依次填补：
`int dp[4][6] = {0}` 相当于把 24 个 int 全填 0；`int m[2][3] = {{1}}` 等价于 `m[0][0]=1` 其余 0；
`int m[2][2] = {1,2,3,4}` 按行主序填。第一项是 `{` 时才按「逐行」处理。

### 17.3 Prim 的边状态

复用 `Edge.state`：`closedge[k].lowcost == 0` ⇒ 顶点 k 已并入生成树，它那条边 `done`；
候选里 `lowcost` 最小的那条 ⇒ `active`。`closedge` 还没初始化完（全是 0）时一律 `normal`，
避免把初始化阶段误读成「全部已并入」。

---

## 20. 哈夫曼树与视图提示（TASK-0012）

### 20.1 三个问题的根因

| 症状 | 根因 | 修法 |
|---|---|---|
| `huffman.c` 全 595 帧没有树 | ①`HT = malloc((m+1)*sizeof(HTNode))` 被当成 1 个结构体（`cells=1`）；②`lchild/rchild` 是 **int 下标**，指针型规则连不出边 | 堆上结构体数组**逐元素展开**（`Mem.Block.count`）+ **下标型树规则** |
| `ch05-huffman` 有 `TREE=142` 帧却只有 1 个孤立结点 | 同上（json 里写了 `view: TREE`，所以"布局名对了、画的是空壳"） | 同上；并用断言钉死"假可视化" |
| Floyd 的 `D[3][3]` 被画成图 | 裸方阵一律按邻接矩阵处理 | 加判据：**单元格被反复改写** ⇒ 距离矩阵 ⇒ `GRID` |

### 20.2 关键实现点

1. **`Mem.Block.count`**：`malloc` 后由强转/赋值的指针类型推断出 `n = size / sizeof(结构体)`（n ≥ 2）；
   `snapshotBlocks()` 按 n 拆成 n 个 `BlockView`（tag = `结构体名[i]`），`idOf(addr)` 对元素地址给独立 id
   —— 否则 13 个 HTNode 共用一个 id，树结点会互相覆盖、边全成了自环。
2. **下标型树**在 `LogicBuilder.treeByIndex()`：根 = `parent ∈ {0,-1}` 且有孩子（多候选取下标最大），
   BFS 用 `lchild/rchild` 下标下钻；`baseOf(Ref(Ptr(Struct)))` 要比 `asStruct` 多解一层（教材的
   `void HuffmanCoding(HuffmanTree &HT, …)` 就是这个形状）。
3. **距离矩阵**判据放在 `bareMatrixGraph()` 之前：`mem.writeCount(addr) >= 2` 即"这个格子被改过两次以上"。
   `Mem` 因此新增跨帧的写计数。

### 20.3 取舍记录（重要）

- **没有做**"1 结点树逐帧判 NONE"：实测会让 `bitree-*`/`bst-*`/`avl`/`threaded` 丢掉 20–51% 的树帧
  （建树过程中本来就只有 1 个结点，那是**准确**而不是假）。改为**整段断言**：某示例全程从未出现
  ≥2 结点的树 ⇒ 判假。`ch05-huffman` 这种真问题仍被拦死（正反两向单测）。
- **n=0 的空树帧**从"显示一个空的二叉树画布"改为 `NONE`（本帧没有可绘制的结构）。这是可见变化，
  涉及 7 个树示例的空帧，但那些帧本来什么都没画。
- **`prettyArgs()` 顺带修了一个真 bug**：原来把示例 json 里 `view`/`input` 也塞进启动器 args，
  粘贴自己的代码时会继承上一个示例的视图提示（实测 Floyd 因此不出矩阵表格）。

---

## 21. 树根选择与距离矩阵整段判定（TASK-0013）

两条都是"判据放错了层"：**树一直都在**（递归形参遮住了根），**距离矩阵也不是"这一帧像什么"**
（而是"这一段执行里它有没有变"）。

### 21.1 树根优先级

```
① 启动配置 view.root 指定的变量
② 最外层帧里符合条件的变量（值的指针/下标非空）
③ 当前帧的变量
```

- `Interpreter.outerVarChain()` **外层优先**（`putIfAbsent`），与 `allVarChain()`（内层覆盖外层，
  给 BARS 取循环下标用）**语义相反、必须并存**。
- 判定触发条件也从"当前帧有 `lchild`"放宽到"当前帧**或**最外层帧有"，否则在被调用函数里
  根本不会尝试画树。
- 当前帧指针指向的结点标 `active`（红色）——遍历的教学点就是"指针走到哪"。
- 下标型树（`treeByIndex`）走同一套根选择。

### 21.2 距离矩阵：整段、只切一次

- `Interpreter` 持有 `boolean[] distanceLock`（每次运行一套），`LogicBuilder.bareMatrixGraph()`
  观察到"某格被改写 ≥2 次"就置位；**置位后本段一律 GRID，不回切**。
- 没观察到时先按邻接矩阵出图（保守兜底）；真邻接矩阵永远不触发，因此全段 `GRAPH`。

### 21.3 附带修复（既有 bug）

`run()` 里重新拼启动配置时用了 `Map.of()`，**示例的实参全被丢成 0**：
`bitree-inorder` 因此只剩 3 帧（`T=NULL`）、`seqlist-insert` 的 `i/e` 一直是 0。
改为 `base.args()` 后示例按 json 的实参运行（`bitree-inorder` 57 帧、in-order 输出 `D B E`）。

---

## 22. 品牌落地（TASK-0014）

| 项 | 值 |
|---|---|
| 产品名 | **构序**（中文） / **StructView**（英文） |
| 窗口标题 | `构序 StructView — 数据结构虚拟实验演示平台` |
| 运行时可执行文件 | `dist\StructView\StructView.exe` |
| 单文件包 | `dist\StructView-portable-<版本>-win64.zip` |
| 图标（打包） | `assets/StructViewLogo.ico`（7 个尺寸 16–256），jpackage `--icon` |
| 图标（运行时） | `src/main/resources/app-icon.png`（`stage.getIcons()`，**加载失败自动降级**） |
| **刻意不改** | Java 包名 `com.dsviz`、`pom.xml` 的 `artifactId`（`dsviz`）、`target/dist/DSViz.jar`、`%APPDATA%\DSViz\ai.json`（已有用户的配置路径） |

---

## 23. UI B1：三列骨架（TASK-0015）

### 23.1 结构

`MainApp` 的装配改为：

```
mainSplit(SplitPane 水平)
 ├─ leftHolder(StackPane)  → codeColumn(720) 或 leftRail(44)
 └─ centerStack(StackPane)
     └─ centerSplit(SplitPane 水平)
         ├─ vertSplit(SplitPane 垂直) → logicView / memView
         └─ CallStackStrip(180/150，可折叠 34)
     └─ SidePanel(380, 覆盖式 overlay，B2 填内容)
```

- **中央变大的唯一来源**：右面板覆盖式，不参与宽度竞争（UI-DESIGN §1.2）。
- `CallStackStrip` 只负责"放哪、多宽、折不折"；帧的绘制仍在 `CallStackView`（渲染逻辑一行未改）。

### 23.2 三条容易踩的坑（实测记录）

1. **响应式不能按分隔条比例算**：SplitPane 会按子项 prefWidth 自行调整比例，必须用 `leftHolder.getWidth()` 实测值；否则 1280 宽下会算出"中央 721"而实际只有 550。
2. **布局早期会传出很小的宽度**：直接按阈值折叠会让左栏/调用栈在启动瞬间被误折，必须 `width < 1200` 直接返回。
3. **StackPane 里的覆盖面板会填满**：必须 `setMaxWidth(380)`，否则"覆盖式 380px"会变成把整个中央盖住。

### 23.3 诊断开关（截图取证用）

`--size=WxH`、`--ui=left-collapsed|call-collapsed|panel-overlay|panel-docked|bottom-compact|bottom-collapsed`、
`--layout-probe`（把三列实际像素打到 stdout 与 `target/layout-probe.txt`）。

---

## 24. UI B2：右侧三 Tab + 设置页 + 布局持久化（TASK-0016）

### 24.1 分工修正（避免同一信息多处展示）

| 区域 | 内容 |
|---|---|
| 底部 | **只放输出**（去掉 Tab 栏） |
| 右侧 | 详情 / 日志 / AI |

（TASK-0018：AI 功能已按 Owner 裁决彻底移除；右侧面板现为「详情」「日志」两 Tab。）

### 24.2 两个存储文件（刻意分开）

| 文件 | 内容 | 损坏时 |
|---|---|---|
| `%APPDATA%\StructView\layout.json` | 左栏/竖条宽与折叠、底部三态、面板模式与宽、窗口尺寸 | 静默回落默认值 |
| `%APPDATA%\StructView\settings.json` | 恢复上次示例、字号、AI 模块开关 | 静默回落默认值 |

**`apiKey` 在类型层面就不存在**（`SettingsStore.Settings` 没有这个字段；密钥仍只在内存/环境变量里）。

### 24.3 实测踩到的三个坑

1. **折叠只换子节点不改 divider**：视觉上"代码栏折叠了"，但 SplitPane 仍按 716px 分配 → 中央宽度一点没变。必须同时 `setDividerPositions(44/总宽)`。
2. **竖条宽度靠 divider 比例会被"上一次的宽度"带偏**：直接给 `callStrip` 设 pref/min/max = 150/180 + `dividerPositions(1.0)` 才稳定。
3. **布局早期宽度为 0**：`applyResponsive` 必须 `width < 1200` 直接返回，否则启动瞬间会把左栏误折叠；落定后 400ms 再算一次校正竖条。

---

## 25. UI B3：`Node.addr` + 逻辑↔内存联动（TASK-0017）

### 25.1 契约（DESIGN v1.4 §A，Owner 已批准）

`Event.Node` 增第 5 分量 `int addr`，并保留 4 参便捷构造（`addr = 0`）。
**地址由引擎给**，视图层不得自行推算——B3 之前正是因为"`Node.id` 与 `BlockView.id` 只有 TREE 同源"才决定加这个分量。

填值规则（实测值）：

| 布局 | 填什么 | 实测 |
|---|---|---|
| TREE | 结构体块地址（与 id 同源） | `0x0F80 / 0x0F98 …` |
| LIST 链式 | 结点块地址 | `0x0F80 / 0x0FA0 …` |
| LIST 顺序存储 | 槽位单元地址（基址 + i×元素大小） | `0x0F80 / 0x0F84 …`（步长 4） |
| BARS | 第 i 柱的数组单元地址 | 步长 4 |
| GRID | 单元格地址 | 行内步长 4 |
| GRAPH | **0**（顶点只是标签） | 全部 0 |

### 25.2 联动实现（全在 UI 层）

- `LogicView`：绘制时记录每个结点矩形（`hitRects`）→ 点击命中 → `select(node)`；选中描红框，被联动命中描蓝框。
- `MemView`：记录块/单元矩形 → 点击命中返回单元 `addr`；`setHighlight(addr,len)` 描蓝框块 + 红框单元。
- `MainApp.wireLinking()`：两个方向互相驱动 + 详情页跟随；**切帧（`seq` 变化）清选中**；`Esc` 取消。
- 地址→块的换算（`blockAt/blockLenAt/nodesAt`）都在 MainApp，视图不做业务判断。

### 25.3 三条顺带修

1. `--dump` / `--perf` / `--freeze-probe` / `--abort-probe` 写完即 `exit(0)`（实测 `--dump` 4 秒 rc=0）。
2. 状态栏口径拆开：`内容 788 · 调用栈 180 · 左栏展开 · 底部展开`（不再把竖条算进"中央"）。
3. `layout.json` 存的 `stripWidth` 与 `--dump` 报的 `callStack` 同源（同一个 `getWidth()`）。

---

## 26. AI 功能已于 2026-12-09 彻底移除（TASK-0018）

Owner 实际使用后判定"用不到" ⇒ 连根拔除（不是隐藏、不是开关）：
删除 `core/ai/**`（13 类）、`core/verify/**`（2 类）、`ui/AiPanel`、`ui/AiSettingsDialog`、
`ui/AdaptDialog` 与 3 个 AI 测试文件（248 → 221 通过 / 0 跳过）；
摘掉 `MainApp` 的 AI 入口/开关/方法、`SidePanel` 的 AI Tab、`SettingsDialog` 的 AI 分类、
`SettingsStore` 的 `aiCheck/aiExplain` 字段。
**保留**：三档判定（`InputVerdict` + `CodeSniffer`，纯本地静态分析）、Jackson（`LaunchConfig` 解析示例 json）、
`Event` 契约、四视图、详情/日志 Tab。旧 `settings.json` 里的未知字段由 Jackson 默认忽略，不影响启动。

---

## 27. 数据结构类型名称的中/英切换（TASK-0020）

**范围刻意收窄**（Owner 裁决）：只翻"类型名"，不引 `I18n`/资源包/全量文案替换。

- `core/runtime/Terms.java`：14 条术语（`zh` / `en`）+ 当前语言（默认 `zh`）；
  每条的 `zh` 就是原 caption 里的原样字符串 ⇒ **中文模式一字不差**（既有断言仍绿）。
- `LogicBuilder` 的 11 处 caption 用 `Terms.t(...)` 拼类型名；括号解释、数量词、
  `note`、报错、三档判定文案**不受影响**。
- 开关：`settings.json` 的 `termLang`（`zh`/`en`，缺省 `zh`，不认识的值按 `zh`）；
  设置页「常规」→「数据结构名称」下拉。**下一次运行**生效（不重启、不重建界面）。
- 两处"术语与说明共用一个左括号"的 caption（下标型二叉树、顺序存储线性表）：
  中英都只替到说明词为止（`二叉树（数组下标表示` ↔ `Binary tree (array-indexed`），
  其余文字原样保留 —— 这是"只换类型名"规则的直接结果。

---

## 28. scanf 空白 / sprintf / 交互输入端到端（TASK-0023）

| 项 | 内容 |
|---|---|
| 目标 | 让「粘一段要 `scanf` 的代码 → 运行 → 在输入条逐项输入 → 跑完」真正可用（此前会静默吃旧示例预填、第二次等待不弹条） |
| 引擎 | `InputSource.skipWhitespace(...)`（C 语义：格式串空白 = 跳过输入空白）；`Interpreter.doScanf` 遇空白调它；`%c` 不带空白仍不跳、`getchar` 不跳；`sprintf` 复用 `formatAll`（与 printf 同一套格式串），写内存 + NUL、返回长度、不产生 stdout，越界（长度+1 > 容量）报运行期错误「sprintf 目标缓冲区太小（需要 X 字节，只有 Y）」 |
| 超时 | `Budget.pauseWall()/resumeWall()`：交互等待期间墙钟暂停（否则用户打字段 >3 s 就被判「执行超时」） |
| 交互链 | `InputSource.Interactive.fill()` 不再把 `onWaiting` 清成 null ⇒ 每次等待都会弹输入条 |
| 粘贴 | `MainApp.onEditorTextChanged`：编辑器内容不再等于已载入示例 ⇒ 清 `sampleInput/sampleInputText/sampleViewLayout/sampleViewRoot`，入口仍是示例填的那个就一并清空 |
| 重跑 | `run()` 开头 `liveInput.close()` 中止旧等待；`onWaiting` 回调与 task 回调用 `liveInput != interactive` 身份判断，旧一轮不得改新状态 |
| 手动输入开关 | `⚙ 诊断 → 手动输入（忽略示例预填）`（默认关）；开时示例也走交互输入条，实参保留 |
| 诊断 | `--manual-input`、`--paste-file=<path>`、`--ui=open-diag`、`--ui=manual-input` |
| 验证 | 244 测试（新增 `ScanfWsSprintfTest` 14 条，含 Owner 中序线索二叉树原样 `src/test/resources/thr-user.c` 端到端）；便携版真键盘/真鼠标取证（粘贴→①档→`%d`→`%c`→前驱 E/后继 F） |

---

## 29. 线索树真根 / 孤立结点摆位 / 线索虚线 / 输入引导（TASK-0024）

| 项 | 内容 |
|---|---|
| 根选择（`LogicBuilder.pickTreeCand`） | 优先级：① `view.root`（最高）→ ② **结构判真根** → ③ 回退原规则（外层帧 → 当前帧）。真根 = 候选集（外层 + 当前帧里带 lchild/rchild 的结构体指针）中，**没有任何"真孩子指针"指向**的结点；`collectChildTargets` 沿 `lchild`（`ltag≠1`）/`rchild`（`rtag≠1`）遍历，无 tag 字段的普通二叉树全部指针都算孩子。多个真根时名字像 `T/root/bt/tree/bitree/btree/...` 加分（只做平分，不单独靠名字）。成环/森林/空树 → 回退，不抛异常 |
| 为什么 | 线索化后全局游标 `pre` 指向中序最后一个结点 C，旧 `candOf(outerRoots)` 按插入顺序先命中 `pre` ⇒ 根选成 C（A 不在 order/depth 默认 (0,0) 四个结点叠在根位置，只剩 3 个可见框） |
| 布局纯函数（`ui.LogicView.treeLayout(nodes, edges, w, h)`，public static） | 正常树公式逐字不变（中序序号 × 深度，xStep≤88、bw≤46、bh≤34、yStep≤74、居中）；没被孩子边覆盖的**孤立结点**单独排在树下方一行/网格（居中、等距、夹在画布内），任意两点坐标不同 |
| 线索虚线（`LogicBuilder.walkTree` + `addThreadEdge`） | `ltag/rtag==1` 时不递归，改为：目标地址 `idOf` 有结点 → 补一条 `Edge(from, tid, "thread", "")`（NULL 线索不画）。`thread` 边不进 `children`，`LogicView.assignTree` 只认 lchild/rchild，故不影响结构定位；视图本来就按 kind=thread 画紫色虚线（`EDGE_THREAD #7C4DD6`） |
| 边数变化（登记） | `threaded`：5 → 10（5 结构 + 5 thread：D→B、E→B、E→A、F→A、F→C）；`thr-user.c`：5 → 10（5 结构 + 5 thread 同上，根从 C 改 A 后 5 条孩子边为 A→B/A→C/B→D/B→E/C→F）；`ch05-thread-tree` 语料：2 结构 + 2 thread（非示例）。其它 55 个示例边数不变（无 `ltag/rtag`） |
| 测例更新 | `HuffmanTreeAndViewHintsTest.assertFrameEdgesOk` 与 `ViewRootAndMatrixVerdictTest.fakeVisualizationGuardStillBites`：TREE 的「边数 = 结点数-1」改判**结构边**（`lchild/rchild` 计数），thread 边不计；并校验每条边端点都是本帧结点 |
| 输入引导（`CodeSniffer.ADAPT_INPUT_FN`） | 集中一处：`gets`（C 标准废弃 + 不安全）、`fgets`（FILE* 文件 IO 不在子集）、`sscanf`（字符串解析）、`getline`（POSIX 扩展）、`getch/getche`（conio.h 非标准）→ 返回 `outOfScope=false`（② NEEDS_ADAPT）+ 原因 + 可照抄改法（`scanf("%s", buf)` / `getchar` 循环）；`scanf` 后紧跟字符串字面量含 `%[` → 同样在嗅探阶段拦（②）。`TypeChecker.BANNED` 移除 `gets/getch`（避免「不做文件 IO / 系统调用」误导）。`cin`/`iostream` 等 C++ 仍 ③ 不变。`Interpreter.doScanf` 的 `%[` 报错补 getchar 改法 hint |
| 验证 | 257 测试（新增 `TreeRootGuidanceTest` 13 条）；`thr-user.c` 根 T 落 A(0x0F80)、6 结点不重叠、5 条线索虚线；56 示例布局回归通过 |

---

## 30. `<limits.h>` 与 `exit()`（TASK-0025）

| 项 | 内容 |
|---|---|
| `<limits.h>` | `MacroExpander.WHITELIST_HEADERS` 加 `"limits.h"`（静默忽略，行号不变）；`preamble.c` 增 `INT_MAX 2147483647`、`INT_MIN (-2147483647 - 1)`、`UINT_MAX 4294967295`（与 `sizeof(int)=4` 一致；`limits.h` 写不写都能用） |
| `exit(status)` | `Builtins.NAMES` + `TypeChecker.BUILTINS` 转正；`CodeSniffer.BANNED_FN` 与 `TypeChecker.BANNED` 去掉 `exit`。`Interpreter.doExit`：`eval(status)` → `emit(Kind.SYSCALL, "调用 exit(n)，程序结束")` → 抛私有 `ExitSignal(status)`（无栈、无 `DsvizError`）；`invoke()` 捕获 `ExitSignal` 返回 `Value.ofInt(status)` ⇒ 程序正常结束、后续语句/调用一条不执行、不发 RETURN 帧；`Event` 契约零改动 |
| 与 return 的区别 | `return` 只结束当前函数（RETURN 帧、回调用者）；`exit` 结束整个程序（不返回调用者） |
| 验证 | `LimitsAndExitTest` 6 条（limits 值/白名单/exit(1)/exit(0)+子函数 exit(2)/三档判定/Owner `huffman-user.c` 原样 4 模式：1→542 帧 WPL=35、4→537/190000、2→386/21、3→3930 帧）；257 → 263 |

---

## 31. UTF-8 字符串字面量 + 录制上限（TASK-0026）

| 项 | 内容 |
|---|---|
| UTF-8 字节 | 字符串字面量写入 `char` 内存一律按 UTF-8（`internString`：`getBytes(UTF_8)`，块大小 = 字节数+1）；`Parser.inferUnsizedLength` 按 UTF-8 字节+1 推 `char s[]` 长度；`sizeof("中文")` 在 `Interpreter` 直接按字面量字节+1；`char s[20] = "中文"` 走 `coerce` 保留 Ptr 源类型 + `LValue.Cell.set` 按源块可用字节拷贝并补零（旧实现按目标 20 字节 readBytes 跨块 → 全 0，ASCII 也中招） |
| 输出/字符串函数 | `%s`：先读字节（`readCBytes`）→ 精度/宽度按字节 → `new String(raw, UTF_8)`；`sprintf` 写回按 UTF-8 字节、容量/返回值均按字节；`strlen`=字节数；`strcpy/strcat` 字节拷贝；`strcmp` 无符号字节比较（返回真实差） |
| 输入 | `InputSource.Prefilled/Interactive` 的流改为 **UTF-8 字节**（`nextChar` 返回 0..255 单字节 ⇒ `%c`/`getchar` 对中文首字节 = 0xE4）；`next()` 取非空白字节段再按 UTF-8 解码成记号；`scanf("%s")` 按 UTF-8 字节写入并检查 字节数+1 ≤ 数组长 |
| 字符常量 | `Lexer.charLit`：值 > 0xFF → `DsvizError.unsupported`「多字节字符常量 '中'」+ hint（改成字符串 `"中"`） |
| MemView | `cellOf`：`char` 字节 ≥ 0x80 显示数值 `228` + 角标 `xE4`（不再把负 byte 当字符打印成乱码） |
| 录制上限 | 上限常量不变（`MAX_EVENTS=20000`、`MAX_BYTES=64MB`、每帧 blocks 200）；`TraceRecorder.emit` 把 `BlockView` 在**跨帧池**里结构去重（record 深 equals），内容相同复用同一不可变实例；`estimate()` 改按「实际新增内容」计费：新块 64 + 每格 64，复用块只计 16；`vars/note/output` 照旧 |
| 不丢输出 | `Driver.run` 用 `EventSink` 包装：每个 emit 的 `e.output()` 先累进独立 `StringBuilder stdoutAll` 再交给 recorder；`finish(recorder, err, entry, inject, fullStdout)` → `RunResult.stdout` 永远完整（截断只影响可回放帧；UI `⚠ truncationNote` 仍在） |
| 实测 | `huffman-user.c` 模式 3：events **5149**（原 3930 被截）、`truncated=false`、9 个 `WPL =`、621 行与 gcc 逐字符一致、约 0.97 s；4 模式 gcc 差分 0 行差异；56 示例布局 diff 0 行；`sort-quick --perf` avg 见报告 |

---

## 32. 视图可读性：内存降噪 + 结构体数组表格 + 帧间 diff + 根标记正名（TASK-0027）

| 项 | 内容 |
|---|---|
| `CellView.state` | `Interpreter.emit` 把本帧 `mem.takeMarks(true/false)` 存到 `curWrote/curRead`，快照期间（`cellOf`）按字节区间 `[addr, addr+t.size())` 与 marks 地址有交集判：写过 → `"swap"`；只读了 → `"active"`；否则 `"normal"`。**只改 state 取值**，不改 `Event` 形状；`cellOf` 各处（char/ptr/double/int/聚合）统一先算 state |
| 表格模型（`ui.MemModel`，纯函数） | `analyze(Event)` → `Analysis(tables, cards, raw, hasStruct)`。`Table(base, fields, rows)`，`Row(index, addr, blockId, cells)`；两类来源：a) `role=struct` 且 `tag=Name[i]` 的 ≥2 行；b) `role=array` 且 cell 键为 `name[i].field` 的 ≥2 行（正则前先 `indexOf('.')` 快筛）。`structCards` = `role=struct`、≥2 简单字段、非数组元素的单结构体块；`rawBlocks` = 其余（含标量变量块/字符串字面量/普通数组）。`MemView` 按 `Event` 引用缓存分析结果（重绘不重算） |
| 内存视图（`ui.MemView`） | 顶部 `表格 | 卡片` 切换（有表才出，默认表格，会话内保持）；栈区只显示 LOCAL，GLOBAL 折叠成「全局变量 N 个 ▸」（点击/`setGlobalsExpanded`）；局部胶囊按文字宽度自适应多行，最多 2 行，余下「…还有 N 个变量」；有结构体可读内容时 `rawBlocks` 折叠成「原始字节（N 块，M 字节）▸」；默认不画箭头，`highlightAddr != 0` 时只画「（选中块里的）它指出的 + 指向它的」并给目标描蓝框；表/卡片单元格按 `state` 上色（swap 粉/active 黄）；`changedCells` 叠金色 ●；点击：折叠行/切换 chip/单元格（`hitTest` 仅认当前实际绘制的格）；`lastCellRects` 键保持 `blockId:原名内下标` |
| 帧间 diff（`ui.FrameDiff`，纯函数） | `compute(prev, cur)` → `Result(newNodes, newEdges, changedCells, changedVars)`；`edgeKey(from->to#kind)`、`cellKey(blockId@addr#k)`；prev 为 null / `cur.seq() <= prev.seq()` → EMPTY（首帧无 diff）；同 id 块且同序同键时逐格快路径比较，仅真变的格拼键。`MainApp.renderCurrent` 取 `player.at(index-1)` 作 prev → `logicView.setFrameDiff` / `memView.setFrameDiff` / `detail().setChangedVars`：LogicView 金圈 + ●（新结点）与金色虚线（新边）；MemView 金点；DetailView 变量行前 `● ` |
| 根 Mark 正名（`LogicBuilder` 仅改 mark 文本） | pointer tree：`rootMarkName(cand.name())`（变量名；空→「根」）；index tree：`rootMarkName(varName) + "[" + root + "]"`（如 `HT[7]`、`HT[13]`，空→`根[7]`）；`treeByIndex` 增 `varName` 参数，`indexTreeAuto` 遍历 entrySet 取变量名。56 示例变化：`huffman` T→`HT[13]`、`ch05-huffman` T→`HT[7]`、`avl-rotate` T→`a`；其余 TREE 示例仍是 `T`（变量名即 T）。`LogicView.drawMarks` 绘制 token 截到 6 字符；`id/side` 不变 |
| 测试更新 | `HuffmanTreeAndViewHintsTest` 根查找与 `TreeRootGuidanceTest.rootId()` 改为取首个 mark（不再硬编码 `"T"`）；新增 `ViewClarityTest` 11 条；278 → 289 |
| 布局/性能 | 56 示例 `ProbeLayouts`（布局/结点/结构边/根 label）与基线 diff 0 行；`--perf` sort-quick 1051 帧 avg 0.17–0.18 ms（≤0.2；FrameDiff 0.009ms + MemModel 0.0115ms/帧） |
