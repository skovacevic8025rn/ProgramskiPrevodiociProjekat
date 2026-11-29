int main() {
    int x = 2;
    {
        int x = 5;
        print(x);
    }
    print(x);
    return 0;
}
