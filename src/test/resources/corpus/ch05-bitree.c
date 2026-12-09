#include <stdio.h>
#include <stdlib.h>
typedef struct TreeNode { char val; struct TreeNode *left, *right; } TreeNode;
TreeNode* create(char val) {
    TreeNode* n = (TreeNode*)malloc(sizeof(TreeNode));
    n->val = val; n->left = n->right = NULL; return n;
}
void preorder(TreeNode* root) {
    if (!root) return;
    printf("访问节点: %c\n", root->val);
    preorder(root->left); preorder(root->right);
}
int tree_depth(TreeNode* root) {
    if (!root) return 0;
    int left_d = tree_depth(root->left);
    int right_d = tree_depth(root->right);
    int d = (left_d > right_d ? left_d : right_d) + 1;
    printf("节点 %c 的深度计算: max(%d, %d) + 1 = %d\n", root->val, left_d, right_d, d);
    return d;
}
int main() {
    TreeNode* A = create('A'); TreeNode* B = create('B'); TreeNode* C = create('C');
    TreeNode* D = create('D'); TreeNode* E = create('E'); TreeNode* F = create('F');
    A->left = B; A->right = C; B->left = D; B->right = E; C->left = F;
    printf("--- 前序遍历 ---\n"); preorder(A);
    printf("\n--- 计算树的深度 ---\n"); tree_depth(A);
    return 0;
}
