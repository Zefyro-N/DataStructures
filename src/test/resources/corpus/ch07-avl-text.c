#include <stdio.h>
void avl_rotations() {
    printf("--- AVL 树失衡调整 ---\n");
    printf("1. LL型 (左子树的左子树插入): 根节点向右旋转 (Right Rotate)\n");
    printf("   根节点X的左孩子Y成为新根, Y的右子树变为X的左子树\n");
    printf("2. RR型 (右子树的右子树插入): 根节点向左旋转 (Left Rotate)\n");
    printf("   根节点X的右孩子Y成为新根, Y的左子树变为X的右子树\n");
    printf("3. LR型: 先对左孩子进行左旋, 再对根节点右旋\n");
    printf("4. RL型: 先对右孩子进行右旋, 再对根节点左旋\n");
}
int main() { avl_rotations(); return 0; }
