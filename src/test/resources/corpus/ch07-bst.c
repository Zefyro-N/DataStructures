#include <stdio.h>
#include <stdlib.h>
typedef struct BSTNode { int data; struct BSTNode *left, *right; } BSTNode;
BSTNode* insert(BSTNode* root, int val) {
    if (root == NULL) {
        printf("空位找到，插入节点 %d\n", val);
        BSTNode* node = (BSTNode*)malloc(sizeof(BSTNode));
        node->data = val; node->left = node->right = NULL;
        return node;
    }
    if (val < root->data) { printf("  %d < %d, 向左走\n", val, root->data); root->left = insert(root->left, val); }
    else if (val > root->data) { printf("  %d > %d, 向右走\n", val, root->data); root->right = insert(root->right, val); }
    return root;
}
int main() {
    int data[] = {45, 24, 53, 12, 37, 93};
    BSTNode* root = NULL;
    printf("--- 构造二叉排序树 ---\n");
    for (int i = 0; i < 6; i++) { printf("插入 %d:\n", data[i]); root = insert(root, data[i]); }
    return 0;
}
