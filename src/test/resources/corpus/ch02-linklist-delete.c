#include <stdio.h>
#include <stdlib.h>
typedef struct Node { int data; struct Node *next; } Node;
void delete_node(Node *head, int target) {
    Node *pre = head;
    Node *p = head->next;
    printf("--- 开始查找并删除节点 %d ---\n", target);
    while (p != NULL && p->data != target) {
        printf("指针移动: pre 指向 %d, p 指向 %d\n", pre->data, p->data);
        pre = p; p = p->next;
    }
    if (p != NULL) {
        printf("找到目标 %d, 执行断开连接: pre(%d)->next = p(%d)->next\n", p->data, pre->data, p->data);
        pre->next = p->next; free(p);
        printf("节点释放完毕。\n");
    } else { printf("未找到目标节点。\n"); }
}
int main() {
    Node *head = (Node*)malloc(sizeof(Node)); head->data = 0;
    Node *n1 = (Node*)malloc(sizeof(Node)); n1->data = 10;
    Node *n2 = (Node*)malloc(sizeof(Node)); n2->data = 20;
    Node *n3 = (Node*)malloc(sizeof(Node)); n3->data = 30;
    head->next = n1; n1->next = n2; n2->next = n3; n3->next = NULL;
    delete_node(head, 20);
    return 0;
}
