#include <stdio.h>
#include <stdlib.h>
typedef struct ThreadNode { char data; struct ThreadNode *left, *right; int ltag, rtag; } ThreadNode;
ThreadNode *pre = NULL;
void in_thread(ThreadNode *p) {
    if(!p) return;
    in_thread(p->left);
    if(!p->left) { p->left = pre; p->ltag = 1; printf("节点 %c 的左线索指向 %c\n", p->data, pre?pre->data:'N'); }
    if(pre && !pre->right) { pre->right = p; pre->rtag = 1; printf("节点 %c 的右线索指向 %c\n", pre->data, p->data); }
    pre = p;
    in_thread(p->right);
}
int main() {
    ThreadNode a={'A',0,0,0,0},b={'B',0,0,0,0},c={'C',0,0,0,0};
    a.left=&b; a.right=&c;
    printf("--- 中序线索化 ---\n"); in_thread(&a); return 0;
}
