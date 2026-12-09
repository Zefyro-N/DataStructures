#include <iostream>
using namespace std;

class Cat
{
public:
	Cat();
	Cat(const Cat &c);
	~Cat();
	static int getNumOfCats();
private:
	static int numOfCats;
};

int Cat::numOfCats = 0;

Cat::Cat()
{
	numOfCats++;
}

Cat::Cat(const Cat &c)
{
	numOfCats++;
}

Cat::~Cat()
{
	numOfCats--;
}

int Cat::getNumOfCats()
{
	return numOfCats;
}

int main()
{
	cout << "程序开始时，内存中的猫对象数目: " << Cat::getNumOfCats() << endl;

	Cat c1;
	cout << "定义 c1 之后: " << Cat::getNumOfCats() << endl;

	Cat c2;
	cout << "定义 c2 之后: " << Cat::getNumOfCats() << endl;

	{
		Cat c3;
		cout << "块作用域内定义 c3 之后: " << Cat::getNumOfCats() << endl;
	}
	cout << "c3 离开作用域被析构之后: " << Cat::getNumOfCats() << endl;

	Cat c4 = c1;
	cout << "用 c1 拷贝构造 c4 之后: " << Cat::getNumOfCats() << endl;

	return 0;
}
