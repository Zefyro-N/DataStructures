#include <stdio.h>
#include <stdlib.h>
typedef struct Node { int data; struct Node *next; } Node;
Node* create(int a[], int n) {
    Node *h = (Node*)malloc(sizeof(Node)); h->next = NULL; Node *t = h;
    for(int i=0; i<n; i++) { Node *p=(Node*)malloc(sizeof(Node)); p->data=a[i]; p->next=NULL; t->next=p; t=p; }
    return h;
}
void merge_list() {
    int a[]={1,3,5}, b[]={2,4,6};
    Node *h1=create(a,3), *h2=create(b,3);
    Node *p1=h1->next, *p2=h2->next, *h3=h1, *t=h3;
    printf("--- 合并两个有序链表 ---\n");
    while(p1 && p2) {
        if(p1->data <= p2->data) {
            printf("选取链表1的节点 %d\n", p1->data);
            t->next=p1; t=p1; p1=p1->next;
        } else {
            printf("选取链表2的节点 %d\n", p2->data);
            t->next=p2; t=p2; p2=p2->next;
        }
    }
    t->next = p1 ? p1 : p2;
    printf("合并完成。\n");
}
int main() { merge_list(); return 0; }
