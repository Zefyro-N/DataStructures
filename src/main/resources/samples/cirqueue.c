typedef struct {
    ElemType *base;
    int       front;   // 队头指针
    int       rear;    // 队尾指针，指向队尾元素的"下一个"
} SqQueue;

Status EnQueue(SqQueue &Q, ElemType e, int maxsize) {
    if ((Q.rear + 1) % maxsize == Q.front) return ERROR;   // 队满
    Q.base[Q.rear] = e;
    Q.rear = (Q.rear + 1) % maxsize;                       // 取模回绕
    return OK;
}

Status DeQueue(SqQueue &Q, ElemType &e, int maxsize) {
    if (Q.front == Q.rear) return ERROR;                   // 队空
    e = Q.base[Q.front];
    Q.front = (Q.front + 1) % maxsize;
    return OK;
}

// 演示：入队 d e，再出队一个（观察 rear / front 在环上跑）
void QueueDemo(SqQueue &Q) {
    EnQueue(Q, 'd', 8);
    EnQueue(Q, 'e', 8);
    ElemType e = 0;
    DeQueue(Q, e, 8);
    printf("dequeue = %c, front = %d, rear = %d\n", (char) e, Q.front, Q.rear);
}
