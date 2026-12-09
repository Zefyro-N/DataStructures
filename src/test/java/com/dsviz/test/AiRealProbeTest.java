package com.dsviz.test;

import com.dsviz.core.ai.*;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 临时探针：用真实 key 抽检 4 类错误（不写 key，只读环境变量）。跑完即删。 */
class AiRealProbeTest {

    private static final String[][] CASES = {
        {"初始化列表位置", "void main(){ int a[3]={1,2,3}; a = {1,2,3}; }",
         "第 2 行第 26 列：这里出现了 '{'：花括号初始化只能写在变量声明里"},
        {"VLA", "void main(){ int n=5; int a[n]; }",
         "第 1 行第 31 列：数组长度必须是整型常量表达式\n提示：本工具不支持变长数组（VLA）"},
        {"goto", "void main(){ int i=0; loop: i++; if(i<3) goto loop; }",
         "第 1 行第 30 列：本工具不支持 goto 与标签（loop:）"},
        {"C++ class", "class Cat { public: int age; }; int main(){ return 0; }",
         "第 1 行第 1 列：这是 C++ 代码（class（类定义））。本工具定位是 C 教学子集"},
    };

    @Test
    void probe() throws Exception {
        String key = System.getenv(AiConfig.ENV_KEY);
        Assumptions.assumeTrue(key != null && !key.isBlank(), "无 key，跳过");
        String url = System.getenv("DSVIZ_AI_URL");
        String model = System.getenv("DSVIZ_AI_MODEL");
        AiClient c = new AiClient(new AiConfig(url, model, key));

        StringBuilder sb = new StringBuilder();
        AiClient.TestConnection tc = c.testConnection();
        sb.append("testConnection ok=").append(tc.ok()).append(" model=").append(tc.modelName())
          .append(" latency=").append(tc.latencyMs()).append("ms\n\n");

        for (String[] cs : CASES) {
            AiResult r = c.explain(AiRequest.ofError(cs[1], cs[2], 1, 1)).join();
            sb.append("######## ").append(cs[0]).append(" ########\n");
            sb.append(r.ok() ? r.text() : ("失败：" + r.message())).append("\n\n");
        }
        Files.writeString(Path.of("D:/PI/work/tmp/ai-real.txt"), sb.toString(), StandardCharsets.UTF_8);
    }
}
