#include <stdio.h>
#include <stdlib.h>
typedef struct Node { int id; struct Node *next; } Node;
void josephus() {
    int n=5, m=3;
    Node *head = (Node*)malloc(sizeof(Node)); head->id=1; head->next=NULL;
    Node *tail = head;
    for(int i=2; i<=n; i++) { Node *p=(Node*)malloc(sizeof(Node)); p->id=i; tail->next=p; tail=p; }
    tail->next = head;
    printf("--- 约瑟夫环 (总人数 %d, 报数 %d) ---\n", n, m);
    Node *pre = tail, *p = head;
    while(p->next != p) {
        for(int i=1; i<m; i++) { pre = p; p = p->next; }
        printf("出列节点: %d\n", p->id);
        pre->next = p->next;
        free(p);
        p = pre->next;
    }
    printf("最后存活节点: %d\n", p->id);
}
int main() { josephus(); return 0; }
