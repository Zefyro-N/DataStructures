#include <stdio.h>
void loser_tree() {
    printf("--- 败者树 (多路归并) 构建过程 ---\n");
    printf("初始化叶子节点(5个归并段当前元素): 10, 9, 20, 6, 12\n");
    printf("内部节点记录败者(较大者):\n");
    printf("比较 10 和 9 -> 10败, 节点记录 10\n");
    printf("比较 20 和 6 -> 20败, 节点记录 20\n");
    printf("比较 9(胜者) 和 6(胜者) -> 9败, 节点记录 9\n");
    printf("根节点记录最后败者 9, 全局胜者(冠军)为 6\n");
    printf("下次只需让 6 所在归并段的下一个元素参与比较即可。\n");
}
int main() { loser_tree(); return 0; }
