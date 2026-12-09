#include <stdio.h>
#include <stdlib.h>
typedef struct DNode { int data; struct DNode *prior, *next; } DNode;
void dlist_insert() {
    DNode *head = (DNode*)malloc(sizeof(DNode)); head->data = 0; head->next = NULL; head->prior = NULL;
    DNode *tail = head;
    printf("--- 双向链表尾部插入 ---\n");
    for (int i = 1; i <= 3; i++) {
        DNode *n = (DNode*)malloc(sizeof(DNode)); n->data = i;
        n->prior = tail; n->next = NULL;
        tail->next = n;
        printf("节点 %d 插入: prior指向 %d, 原尾节点 next 指向 %d\n", i, n->prior->data, tail->data);
        tail = n;
    }
}
int main() { dlist_insert(); return 0; }
