// 递归求阶乘：验证调用栈（frames）逐层压入与逐层返回
int Fact(int n) {
    if (n <= 1)
        return 1;
    return n * Fact(n - 1);
}
