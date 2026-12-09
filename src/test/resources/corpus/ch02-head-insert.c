#include <stdio.h>
#include <stdlib.h>
typedef struct Node { int data; struct Node *next; } Node;
void head_insert() {
    Node *head = NULL;
    int arr[] = {1, 2, 3, 4};
    printf("--- 单链表头插法 ---\n");
    for (int i = 0; i < 4; i++) {
        Node *new_node = (Node*)malloc(sizeof(Node));
        new_node->data = arr[i];
        new_node->next = head;
        head = new_node;
        printf("插入节点 %d, 新头节点为 %d\n", arr[i], head->data);
    }
}
int main() { head_insert(); return 0; }
