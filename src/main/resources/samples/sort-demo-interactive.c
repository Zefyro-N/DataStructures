/* 示例代码：Zefyro-N（本项目 Owner 本人编写，取自 Experiment5_SortSearch） */
#include <stdio.h>
#include <stdlib.h>
#include <time.h>

#define N 30

int a[N];
int b[N];

void gen_data(void);
void input_data(void);
void copy_data(void);
void show(int x[], int n);
void bubble_sort(int x[], int n, int *pass, int *cmp, int *swp);
int seq_search(int x[], int n, int key, int *cmp);
int bin_search(int x[], int n, int key, int *cmp);
void insert_sort(int x[], int n);
int partition(int x[], int low, int high);
void quick_sort(int x[], int low, int high, int *pass);
void shell_sort(int x[], int n);

void gen_data(void)
{
	int i;

	srand((unsigned)time(NULL));
	for (i = 0; i < N; i++)
		a[i] = rand() % 100;
}

void input_data(void)
{
	int i;

	printf("请依次输入 %d 个整数: ", N);
	for (i = 0; i < N; i++)
		scanf("%d", &a[i]);
}

void copy_data(void)
{
	int i;

	for (i = 0; i < N; i++)
		b[i] = a[i];
}

void show(int x[], int n)
{
	int i;

	for (i = 0; i < n; i++)
		printf("%3d", x[i]);
	printf("\n");
}

void bubble_sort(int x[], int n, int *pass, int *cmp, int *swp)
{
	int i, j, t, flag;

	*pass = 0;
	*cmp = 0;
	*swp = 0;
	for (i = 0; i < n - 1; i++)
	{
		flag = 0;
		for (j = 0; j < n - 1 - i; j++)
		{
			(*cmp)++;
			if (x[j] > x[j + 1])
			{
				t = x[j];
				x[j] = x[j + 1];
				x[j + 1] = t;
				(*swp)++;
				flag = 1;
			}
		}
		(*pass)++;
		if (flag == 0)
			break;
	}
}

int seq_search(int x[], int n, int key, int *cmp)
{
	int i;

	*cmp = 0;
	for (i = 0; i < n; i++)
	{
		(*cmp)++;
		if (x[i] == key)
			return i;
	}
	return -1;
}

int bin_search(int x[], int n, int key, int *cmp)
{
	int low = 0;
	int high = n - 1;
	int mid, k = 0;

	*cmp = 0;
	while (low <= high)
	{
		mid = (low + high) / 2;
		(*cmp)++;
		k++;
		if (x[mid] == key)
		{
			printf("    第 %d 次比较: low=%2d high=%2d mid=%2d x[%2d]=%3d 相等, 查找成功\n", k, low, high, mid, mid, x[mid]);
			return mid;
		}
		else if (x[mid] > key)
		{
			printf("    第 %d 次比较: low=%2d high=%2d mid=%2d x[%2d]=%3d 大于关键字, 转左半区\n", k, low, high, mid, mid, x[mid]);
			high = mid - 1;
		}
		else
		{
			printf("    第 %d 次比较: low=%2d high=%2d mid=%2d x[%2d]=%3d 小于关键字, 转右半区\n", k, low, high, mid, mid, x[mid]);
			low = mid + 1;
		}
	}
	printf("    low=%d 大于 high=%d, 区间为空, 查找失败\n", low, high);
	return -1;
}

void insert_sort(int x[], int n)
{
	int i, j, t;

	for (i = 1; i < n; i++)
	{
		t = x[i];
		j = i - 1;
		while (j >= 0 && x[j] > t)
		{
			x[j + 1] = x[j];
			j--;
		}
		x[j + 1] = t;
		printf("第 %2d 趟(把 %2d 插入到位): ", i, t);
		show(x, n);
	}
}

int partition(int x[], int low, int high)
{
	int pivot = x[low];

	while (low < high)
	{
		while (low < high && x[high] >= pivot)
			high--;
		x[low] = x[high];
		while (low < high && x[low] <= pivot)
			low++;
		x[high] = x[low];
	}
	x[low] = pivot;
	return low;
}

void quick_sort(int x[], int low, int high, int *pass)
{
	int p;

	if (low < high)
	{
		p = partition(x, low, high);
		(*pass)++;
		printf("第 %2d 趟(区间 [%2d,%2d] 的枢轴归位到下标 %2d): ", *pass, low, high, p);
		show(x, N);
		quick_sort(x, low, p - 1, pass);
		quick_sort(x, p + 1, high, pass);
	}
}

void shell_sort(int x[], int n)
{
	int i, j, d, t;

	for (d = n / 2; d >= 1; d = d / 2)
	{
		for (i = d; i < n; i++)
		{
			t = x[i];
			j = i - d;
			while (j >= 0 && x[j] > t)
			{
				x[j + d] = x[j];
				j = j - d;
			}
			x[j + d] = t;
		}
		printf("增量 d=%-2d 排序后: ", d);
		show(x, n);
	}
}

int main()
{
	int mode, key, pos, cmp, pass, swp;

	printf("请选择原始数据来源(1=随机生成, 2=手工输入 %d 个数): ", N);
	scanf("%d", &mode);
	if (mode == 2)
		input_data();
	else
		gen_data();

	printf("\n========== 原始数据(共 %d 个) ==========\n", N);
	show(a, N);

	copy_data();
	bubble_sort(b, N, &pass, &cmp, &swp);
	printf("\n========== 1. 冒泡排序 ==========\n");
	printf("共进行 %d 趟, 比较 %d 次, 交换 %d 次\n", pass, cmp, swp);
	printf("排序结果: ");
	show(b, N);

	printf("\n========== 2. 在已排序数据中查找 ==========\n");
	printf("请输入要查找的关键字: ");
	scanf("%d", &key);

	printf("\n顺序查找:\n");
	pos = seq_search(b, N, key, &cmp);
	if (pos == -1)
		printf("  查找失败, 共比较 %d 次\n", cmp);
	else
		printf("  查找成功, 关键字 %d 位于下标 %d(第 %d 个位置), 比较 %d 次\n", key, pos, pos + 1, cmp);

	printf("\n折半查找:\n");
	pos = bin_search(b, N, key, &cmp);
	if (pos == -1)
		printf("  查找失败, 共比较 %d 次\n", cmp);
	else
		printf("  查找成功, 关键字 %d 位于下标 %d(第 %d 个位置), 比较 %d 次\n", key, pos, pos + 1, cmp);

	printf("\n========== 3. 插入排序(输出每一趟) ==========\n");
	copy_data();
	insert_sort(b, N);

	printf("\n========== 4. 快速排序(输出每一趟) ==========\n");
	copy_data();
	pass = 0;
	quick_sort(b, 0, N - 1, &pass);
	printf("共完成 %d 趟划分\n", pass);

	printf("\n========== 5. 希尔排序(输出每一趟) ==========\n");
	copy_data();
	shell_sort(b, N);

	printf("\n");
	return 0;
}
