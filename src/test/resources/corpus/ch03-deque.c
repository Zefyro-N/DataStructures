#include <stdio.h>
#define MAX 5
int deque[MAX]; int front = -1, rear = -1;
void insert_front(int val) {
    if(front == -1) { front = rear = 0; deque[front] = val; }
    else if(front > 0) { deque[--front] = val; }
    printf("前端插入 %d, front=%d, rear=%d\n", val, front, rear);
}
void insert_rear(int val) {
    if(front == -1) { front = rear = 0; deque[front] = val; }
    else if(rear < MAX - 1) { deque[++rear] = val; }
    printf("后端插入 %d, front=%d, rear=%d\n", val, front, rear);
}
void deque_test() {
    printf("--- 双端队列测试 ---\n");
    insert_rear(10); insert_rear(20);
    insert_front(5); insert_front(1);
}
int main() { deque_test(); return 0; }
