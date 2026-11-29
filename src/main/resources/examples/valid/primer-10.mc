int main() {
    int x = 2;
    {
        int x = x + 3;
        print(x);
    }
    print(x);
    return 0;
}
