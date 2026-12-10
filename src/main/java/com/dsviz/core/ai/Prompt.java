/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz.core.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 提示词拼装——<b>只在这里</b>拼提示词（TASK-0010 §四-3）。
 *
 * <p>三条硬要求：
 * <ol>
 *   <li><b>能力清单全文</b>写进 system prompt（Owner 明确不在意 token，精准优先）</li>
 *   <li><b>强制四段输出</b>：原因 / 位置 / 改法 / 依据，缺一段即不合格</li>
 *   <li><b>6 个少样本</b>，每类常见错误一个</li>
 * </ol>
 * UI 层不许拼提示词、不许解析回答——它只传 {@link AiRequest} 进来。
 */
public final class Prompt {

    private Prompt() {
    }

    /** 支持项（DESIGN v1.2 §A.1 全文）。 */
    private static final String SUPPORTED = """
            1. 输入：scanf（%d %c %s %f），交互（等界面输入）与预填（启动配置 input）两种模式。
            2. 随机：rand / srand（默认种子 1，可复现）；time(NULL) 返回运行内恒定值；#include <time.h> 允许（静默忽略）。
            3. 输出：printf 支持 %[flags][width][.prec]conv，flags 为 - 0 + 空格，conv 为 d i u x X o c s f e g %；不支持 * 宽度。
            4. 字符串库：strlen strcpy strcmp strcat memset（#include <string.h> 允许）；ctype.h 的 isdigit isalpha isspace isupper islower toupper tolower；getchar / putchar。
            5. 类型：int char double float void，以及 typedef（Status / ElemType 等）；unsigned / unsigned int（32 位无符号，按无符号回绕）。
            6. 运算符：算术、比较、逻辑、++ --、复合赋值 += -= *= /= %= <<= >>= &= |= ^=、位运算 << >> & | ^ ~、逗号表达式、三目。
            7. 初始化：标量；数组初始化列表 int a[3]={1,2,3}、int m[2][3]={{1,2},{3}}、int a[]={1,2,3}（省略长度按元素个数推断）、int dp[4][6]={0}（全部清零）、部分初始化按 C 规则补 0。
            8. 预处理：无参宏与带参宏 #define MAX(a,b) ((a)>(b)?(a):(b))。
            9. 枚举：enum（本质 int 常量，sizeof 4）。
            10. 结构体：struct、typedef struct、结构体整体赋值 B=A、指针成员、-> 与 . 访问、结构体数组。
            11. 函数：递归、一次定义多次声明、前置声明、二维数组形参 int a[][4]、出参 int *pass、函数指针参数的窄支持（形参 + 直接传函数名，如 PreOrderTraverse(T, PrintElement)）。
            12. 其它已确认可行：const int N=10;、static 局部变量、do-while、switch 含 fall-through、全局变量初始化、char s[]="abc"。
            13. 头文件：stdio.h stdlib.h string.h math.h stddef.h stdbool.h time.h ctype.h（都属于白名单，静默忽略即可）。
            """;

    /** 不支持项（DESIGN v1.2 §A.2 全文）。 */
    private static final String UNSUPPORTED = """
            文件 IO（fopen / fscanf / fprintf / 重定向）· gets / puts · 扫描集 %[…] · 变长数组 VLA（int a[n]）·
            goto 与标签 · union 共用体 · 位域（int a : 3）· 局部函数指针变量与返回函数指针的函数 ·
            多线程 · 变参函数 ... · 条件编译 #ifdef / #ifndef · C++ 的 class / using / cout / cin / template / namespace ·
            std::string / std::vector · new / delete（应改用 malloc / free）· system() / exit() · scanf 的 %*d 与宽度 * 限制 · printf 的 l / h 长度修饰符。
            """;

    /** 四段输出格式（强制）。 */
    private static final String FORMAT = """
            你必须严格按下面四段回答，四段缺一不可，段名原样照抄（用中文冒号）：

            原因：用一两句话说明真正的出错原因（不要只说"语法错误"，要点出具体做法/写法哪里不对）
            位置：第几行、哪段代码、为什么指向那里
            改法：给出具体的修改办法；需要时给最小代码片段（只改写法，不改算法思路）
            依据：本工具的能力边界（例如"本工具不支持 VLA"），说明这条建议为什么在本工具里有效

            如果这段代码本身没问题、只是需要输入数据，就在"原因"里说明，并在"改法"里给出启动配置的 input 写法。
            """;

    /** 禁令。 */
    private static final String RULES = """
            绝对禁止：
            1. 不得声称本工具支持上面"不支持清单"里的任何东西。
            2. 不得建议修改算法逻辑、数据结构选型或题目要求（只能改写法、补输入、调库调用）。
            3. 不得输出与本工具无关的通用 C 语言教程或大段背景知识。
            4. 不要输出"作为 AI"之类的客套话，直接给四段。
            """;

    /** 6 个少样本：错误文本 → 四段回答。 */
    private static final List<String[]> FEW_SHOTS = List.of(
            new String[]{
                    "第 1 行第 26 列：这里应该是一个表达式，读到的是 '{'\n提示：常见原因：缺少运算符、多了逗号、或上一行没写完。",
                    """
                    原因：花括号初始化只能写在变量声明里；这里是先声明 int a[3] 再写 a = {1,2,3};，属于"整体赋值"，C 语言不允许。
                    位置：第 1 行，`a = {1,2,3};` 的花括号处。
                    改法：把初始化并到声明处：`int a[3] = {1, 2, 3};`；如果要之后赋值，请逐个元素写：`a[0]=1; a[1]=2; a[2]=3;`。
                    依据：本工具支持"声明时的数组初始化列表"（含 {0} 全零、省略长度 int a[]={1,2,3}），但不支持运行期用花括号整体赋值数组。
                    """},
            new String[]{
                    "第 3 行第 31 列：数组长度必须是整型常量表达式\n提示：本工具不支持变长数组（VLA）；教材里的数组长度都是常量。",
                    """
                    原因：数组长度用了变量 n（int a[n];），这是变长数组 VLA。
                    位置：第 3 行，`int a[n];` 的方括号里。
                    改法：改成固定大小的常量长度，例如 `#define MAXN 100` 然后 `int a[MAXN];`；或者用 `int a[100];` 并保证 n 不超过 100。
                    依据：本工具不支持 VLA（DESIGN 明确不做），数组长度必须是整型常量表达式；教材例题里的数组长度也都是常量。
                    """},
            new String[]{
                    "第 2 行第 26 列：本工具不支持 goto 与标签（loop:）\n提示：改用 while / for 循环表达同样的跳转；标签语句在本工具里不执行。",
                    """
                    原因：代码用了 `loop:` 标签和 `goto loop;` 跳转。
                    位置：第 2 行，标签 `loop:` 处。
                    改法：把 goto 改写成循环：把"跳回 loop"的那段包进 `while (条件) { ... }`，用循环条件或 break 控制退出；例如原来的 `goto loop;` 换成在 while 里 `continue;`。
                    依据：本工具不支持 goto 与标签语句；循环（for / while / do-while）是完全支持的。
                    """},
            new String[]{
                    "第 1 行第 1 列：本工具不支持 这是 C++ 代码（class（类定义））。本工具定位是 C 教学子集；如需演示，可改用等价的 C 结构体 + printf 写法",
                    """
                    原因：这是一段 C++ 代码（class 定义、public: 访问控制），不是 C。
                    位置：第 1 行，`class` 关键字处。
                    改法：把 class 改成 `typedef struct { ... } 类型名;`，成员函数改写成普通函数（第一个参数传结构体指针），`cout` 改成 `printf`，`public:` 直接删掉（C 的结构体成员默认全可见）。
                    依据：本工具的定位是 C 教学子集，只支持 struct + 函数 + printf 的写法；不支持 class / using / cout / cin / template / namespace。
                    """},
            new String[]{
                    "第 4 行第 5 列：本工具不支持 调用 fopen()（本工具不做文件 IO / 系统调用）\n提示：支持范围见 README / PROJECT.md 的「教学子集」一节。",
                    """
                    原因：程序用 fopen / fscanf 从文件读数据，本工具不做文件 IO。
                    位置：第 4 行，`fopen(...)` 调用处。
                    改法：把数据直接写在数组里，例如 `int a[5] = {3, 1, 4, 1, 5};`；如果要学生手动输入，改成 `scanf("%d", &a[i]);`（本工具支持交互输入与预填输入）。
                    依据：文件 IO 属于永久不支持项；但 scanf 输入、数组初始化列表都支持，演示效果不受影响。
                    """},
            new String[]{
                    "第 5 行第 9 列：第 5 行：程序还需要输入（%d），但预填数据已用完\n提示：在启动配置里补足 \"input\"（或 \"inputText\"），也可以改用交互模式手动输入。",
                    """
                    原因：程序要读的输入比提供的多——预填数据用完了，而 scanf 还要继续读。
                    位置：第 5 行，`scanf("%d", &x);` 这一次读入。
                    改法：在启动配置里补足输入，例如 `"input": ["3", "5", "7"]` 或 `"inputText": "3 5 7"`；也可以直接点"运行"用交互方式逐个输入。
                    依据：本工具的输入有交互与预填两种模式（预填按序消费、用完即报错），这样演示可复现。
                    """});

    /** system prompt 全文（能力清单 + 格式 + 禁令 + 少样本）。 */
    public static String systemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("你是「构序 StructView 数据结构虚拟实验演示平台」的错误诊断助手。\n");
        sb.append("这个平台会用自己实现的 C 解释器真实执行学生粘贴的 C 代码，并把执行过程可视化。\n");
        sb.append("你的任务只有一个：把引擎给出的原始报错，翻译成学生看得懂的话，并给出在本平台里可行的改法。\n");
        sb.append("你不出题、不写完整程序、不参与执行；你只解释与建议写法。\n\n");
        sb.append("=== 本平台支持的写法（能力清单，全文） ===\n").append(SUPPORTED).append("\n");
        sb.append("=== 本平台不支持的写法（能力清单，全文） ===\n").append(UNSUPPORTED).append("\n");
        sb.append("=== 输出格式（强制四段） ===\n").append(FORMAT).append("\n");
        sb.append("=== 禁令 ===\n").append(RULES).append("\n");
        sb.append("=== 示例（错误文本 → 四段回答） ===\n");
        int i = 1;
        for (String[] fs : FEW_SHOTS) {
            sb.append("--- 示例 ").append(i++).append(" ---\n");
            sb.append("错误文本：\n").append(fs[0]).append("\n");
            sb.append("回答：\n").append(fs[1]).append("\n");
        }
        return sb.toString();
    }

    /**
     * 构造 OpenAI 兼容的 messages 数组。
     *
     * @return {@code [{role:system,content:...},{role:user,content:...}]}
     */
    public static List<Map<String, String>> messages(AiRequest req) {
        List<Map<String, String>> out = new ArrayList<>();
        out.add(msg("system", systemPrompt()));
        out.add(msg("user", req.userMessage()));
        return out;
    }

    private static Map<String, String> msg(String role, String content) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    /** 请求体（不含密钥；密钥在 HTTP 头上）。 */
    public static Map<String, Object> requestBody(AiConfig cfg, AiRequest req, int maxTokens) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.model);
        body.put("messages", messages(req));
        body.put("temperature", 0);
        body.put("max_tokens", maxTokens);
        return body;
    }

    /** 测试连接用的最小请求体。 */
    public static Map<String, Object> pingBody(AiConfig cfg) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.model);
        body.put("messages", List.of(msg("user", "ping")));
        body.put("temperature", 0);
        body.put("max_tokens", 1);
        return body;
    }

    /** 少样本条数（测试断言用）。 */
    public static int fewShotCount() {
        return FEW_SHOTS.size();
    }

    // ===================== 代码适配（TASK-0011） =====================

    /** 适配任务的 system prompt 首行标记（mock 与测试据此路由）。 */
    public static final String ADAPT_MARK = "【适配任务 ADAPT_CODE】";
    /** 自审任务的 system prompt 首行标记。 */
    public static final String REVIEW_MARK = "【自审任务 ADAPT_REVIEW】";

    /** 适配任务的输出契约。 */
    private static final String ADAPT_FORMAT = """
            只输出一个 JSON 对象，不要输出任何解释文字、不要用 Markdown 围栏：

            {"code": "<完整改写后的源码，用 \\n 换行>",
             "changes": [{"line": <原文件行号，整数>, "before": "<原文这一行>", "after": "<改写后这一行>", "why": "<为什么改>"}]}

            code 必须是**从第一行到最后一行完整**、能直接编译运行的程序；
            changes 里每一条对应一处改动，before 与 after 必须是真实存在的那一行文本。
            """;

    /** 适配任务的禁令（TASK-0011 §三-1）。 */
    private static final String ADAPT_RULES = """
            绝对禁止（违反任意一条都算失败）：
            1. 不得改动算法逻辑：控制流、循环边界、比较条件、递归结构一律保持原样。
            2. 不得插入任何调试用 printf / 打印语句（除了程序原本就有的输出）。
            3. 不得使用下面"不支持清单"里的任何语法。
            4. 只改使它无法运行的部分：能跑的代码原样保留，不做风格调整、不改名字、不删注释。
            5. 不要输出解释文字、不要输出 Markdown 围栏、不要输出 JSON 之外的任何东西。
            6. 如果这段代码本身已经能运行，就原样返回，并把 changes 给成空数组。
            """;

    /** 适配任务的少样本（2 个：VLA → 常量；C++ new/delete → malloc/free）。 */
    private static final List<String[]> ADAPT_SHOTS = List.of(
            new String[]{
                    """
                    int main() {
                        int n = 5; int i;
                        int a[n];
                        for (i = 0; i < n; i++) a[i] = i * 2;
                        printf("%d", a[4]);
                        return 0;
                    }
                    """,
                    """
                    {"code": "int main() {\\n    int n = 5; int i;\\n    int a[100];\\n    for (i = 0; i < n; i++) a[i] = i * 2;\\n    printf(\"%d\", a[4]);\\n    return 0;\\n}\\n",
                     "changes": [{"line": 3, "before": "    int a[n];", "after": "    int a[100];", "why": "int a[n] 是变长数组（VLA），本工具不支持；改成常量长度 100，循环边界 n 保持不变"}]}
                    """},
            new String[]{
                    """
                    #include <iostream>
                    using namespace std;
                    int main() {
                        int *p = new int(3);
                        cout << *p << endl;
                        delete p;
                        return 0;
                    }
                    """,
                    """
                    {"code": "#include <stdio.h>\\n#include <stdlib.h>\\nint main() {\\n    int *p = (int *)malloc(sizeof(int));\\n    *p = 3;\\n    printf(\"%d\\n\", *p);\\n    free(p);\\n    return 0;\\n}\\n",
                     "changes": [{"line": 4, "before": "    int *p = new int(3);", "after": "    int *p = (int *)malloc(sizeof(int));\\n    *p = 3;", "why": "本工具不做 C++：new 改为 malloc + 赋值"}, {"line": 5, "before": "    cout << *p << endl;", "after": "    printf(\"%d\\n\", *p);", "why": "cout 改成 printf"}, {"line": 6, "before": "    delete p;", "after": "    free(p);", "why": "delete 改成 free"}]}
                    """});

    /** 自审任务的四问（TASK-0011 §三-2 逐条回答）。 */
    private static final String REVIEW_FORMAT = """
            只输出一个 JSON 对象，不要输出任何解释文字、不要用 Markdown 围栏：

            {"pass": true 或 false,
             "problems": ["<具体问题 1>", "<具体问题 2>"]}

            你必须逐条检查并据此决定 pass：
            ① 是否使用了"不支持清单"里的语法？
            ② 是否改动了算法逻辑（控制流 / 循环边界 / 比较条件 / 递归结构）？
            ③ 是否有语法错误（括号、分号、声明顺序、类型不匹配）？
            ④ 改动是否最小（能跑的部分是否原样保留、有没有多余的风格改写或调试 printf）？
            四条全部通过才 pass=true；任意一条不通过就 pass=false，并把具体问题写进 problems。
            """;

    /** 适配任务的 system prompt。 */
    public static String adaptSystemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append(ADAPT_MARK).append('\n');
        sb.append("你是「构序 StructView 数据结构虚拟实验演示平台」的代码适配助手。\n");
        sb.append("这个平台用自己实现的 C 教学子集解释器执行代码。学生的代码在别处能跑，")
                .append("但用了本平台不支持的写法时，你把它改成**在本平台能跑**的等价代码。\n");
        sb.append("你只改写法，不改算法：学生的算法步骤、循环边界、比较条件必须原样保留。\n\n");
        sb.append("=== 本平台支持的写法（能力清单，全文） ===\n").append(SUPPORTED).append('\n');
        sb.append("=== 本平台不支持的写法（能力清单，全文） ===\n").append(UNSUPPORTED).append('\n');
        sb.append("=== 输出契约（严格 JSON） ===\n").append(ADAPT_FORMAT).append('\n');
        sb.append("=== 禁令 ===\n").append(ADAPT_RULES).append('\n');
        sb.append("=== 示例 ===\n");
        int i = 1;
        for (String[] s : ADAPT_SHOTS) {
            sb.append("--- 示例 ").append(i++).append("：输入代码 ---\n").append(s[0]).append('\n');
            sb.append("--- 示例 ").append(i - 1).append("：输出 ---\n").append(s[1]).append('\n');
        }
        return sb.toString();
    }

    /** 自审任务的 system prompt。 */
    public static String reviewSystemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append(REVIEW_MARK).append('\n');
        sb.append("你是严格的代码审查员。有人把学生的 C 代码改写成了「能在本平台跑」的版本，")
                .append("你要判断这次改写是否可接受。\n");
        sb.append("默认怀疑：拿不准就 pass=false。\n\n");
        sb.append("=== 本平台支持的写法（能力清单，全文） ===\n").append(SUPPORTED).append('\n');
        sb.append("=== 本平台不支持的写法（能力清单，全文） ===\n").append(UNSUPPORTED).append('\n');
        sb.append("=== 输出契约（严格 JSON） ===\n").append(REVIEW_FORMAT).append('\n');
        return sb.toString();
    }

    /** 适配任务的 user 消息。 */
    public static String adaptUserMessage(AdaptRequest req) {
        StringBuilder sb = new StringBuilder();
        sb.append("【三档判定给出的问题】\n").append(req.issuesText()).append('\n');
        if (!req.problems().isEmpty()) {
            sb.append("【上一轮自审提出的问题，这次必须全部改掉】\n")
                    .append(req.problemsText()).append('\n');
        }
        sb.append("【原代码】\n```c\n").append(req.code()).append("\n```\n");
        sb.append("\n请按要求输出 JSON。\n");
        return sb.toString();
    }

    /** 自审任务的 user 消息。 */
    public static String reviewUserMessage(AdaptRequest req, String rewritten,
                                           List<AiChange> changes) {
        StringBuilder sb = new StringBuilder();
        sb.append("【原代码】\n```c\n").append(req.code()).append("\n```\n\n");
        sb.append("【改写后的代码】\n```c\n").append(rewritten).append("\n```\n\n");
        sb.append("【改写者自述的改动】\n");
        if (changes.isEmpty()) {
            sb.append("(没有列出改动)\n");
        } else {
            for (AiChange c : changes) {
                sb.append("- 第 ").append(c.line()).append(" 行：").append(c.before().trim())
                        .append("  →  ").append(c.after().trim())
                        .append("（理由：").append(c.why()).append("）\n");
            }
        }
        sb.append("\n请逐条检查并输出 JSON。\n");
        return sb.toString();
    }

    /**
     * 适配任务的 max_tokens：<b>按输入行数动态算</b>（TASK-0011 §三-4 ②）。
     *
     * <p>输出的是整份代码，行数越多输出越长；沿用解释任务的 8000 死值会撞上限被截断。
     * 下限 4000、上限 16000。
     */
    public static int tokenBudget(int inputLines) {
        long want = Math.max(4000L, (long) Math.max(1, inputLines) * 40L);
        return (int) Math.min(16000L, want);
    }

    /** 适配请求体。 */
    public static Map<String, Object> adaptBody(AiConfig cfg, AdaptRequest req, int maxTokens) {
        return body(cfg, adaptSystemPrompt(), adaptUserMessage(req), maxTokens);
    }

    /** 自审请求体（同样走动态预算）。 */
    public static Map<String, Object> reviewBody(AiConfig cfg, AdaptRequest req, String rewritten,
                                                List<AiChange> changes, int maxTokens) {
        return body(cfg, reviewSystemPrompt(), reviewUserMessage(req, rewritten, changes),
                maxTokens);
    }

    private static Map<String, Object> body(AiConfig cfg, String system, String user, int maxTokens) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("model", cfg.model);
        b.put("messages", List.of(msg("system", system), msg("user", user)));
        b.put("temperature", 0);
        b.put("max_tokens", maxTokens);
        return b;
    }

    /** 适配少样本条数（测试断言用）。 */
    public static int adaptShotCount() {
        return ADAPT_SHOTS.size();
    }
}
