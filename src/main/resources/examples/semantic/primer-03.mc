int max(int a, int b) {
    if (a > b) { return a; }
    return b;
}

int max(int x, int y) {
    if (x < y) { return y; }
    return x;
}

int main() {
    print(max(3, 8));
    return 0;
}
