#include <stdio.h>
#include <stdlib.h>
typedef struct Node { char data; struct Node *left, *right; } Node;
int count_leaves(Node *root) {
    if(!root) return 0;
    if(!root->left && !root->right) { printf("找到叶子节点: %c\n", root->data); return 1; }
    return count_leaves(root->left) + count_leaves(root->right);
}
int main() {
    Node a={'A'},b={'B'},c={'C'},d={'D'};
    a.left=&b; a.right=&c; b.left=&d; b.right=NULL;
    c.left=c.right=d.left=d.right=NULL;
    printf("叶子总数: %d\n", count_leaves(&a)); return 0;
}
