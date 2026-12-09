#include <stdio.h>
void left_child_right_sibling() {
    printf("--- 树转二叉树 (左孩子右兄弟) ---\n");
    printf("1. 节点 A 的三个孩子 B, C, D\n");
    printf("2. A 的左指针连 B (第一个孩子)\n");
    printf("3. B 的右指针连 C, C 的右指针连 D (兄弟相连)\n");
    printf("4. 断开 A 到 C, D 的直接连接\n");
}
int main() { left_child_right_sibling(); return 0; }
