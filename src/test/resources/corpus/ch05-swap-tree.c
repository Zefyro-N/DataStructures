#include <stdio.h>
#include <stdlib.h>
typedef struct Node { char data; struct Node *left, *right; } Node;
void swap_tree(Node *root) {
    if(!root) return;
    printf("交换节点 %c 的左右子树\n", root->data);
    Node *temp = root->left;
    root->left = root->right;
    root->right = temp;
    swap_tree(root->left);
    swap_tree(root->right);
}
int main() {
    Node a={'A'},b={'B'},c={'C'};
    a.left=&b; a.right=&c; b.left=b.right=c.left=c.right=NULL;
    swap_tree(&a); return 0;
}
