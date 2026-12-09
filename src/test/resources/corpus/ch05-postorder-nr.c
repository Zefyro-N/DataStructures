#include <stdio.h>
#include <stdlib.h>
typedef struct Node { char data; struct Node *left, *right; } Node;
void postorder_non_recursive(Node *root) {
    Node *stack1[10], *stack2[10]; int top1=-1, top2=-1;
    stack1[++top1] = root;
    printf("--- 后序遍历 (双栈法) ---\n");
    while(top1 != -1) {
        Node *curr = stack1[top1--];
        printf("节点 %c 入辅助栈\n", curr->data);
        stack2[++top2] = curr;
        if(curr->left) stack1[++top1] = curr->left;
        if(curr->right) stack1[++top1] = curr->right;
    }
    printf("输出: ");
    while(top2 != -1) printf("%c ", stack2[top2--]->data);
    printf("\n");
}
int main() {
    Node a={'A'},b={'B'},c={'C'};
    a.left=&b; a.right=&c; b.left=b.right=c.left=c.right=NULL;
    postorder_non_recursive(&a); return 0;
}
