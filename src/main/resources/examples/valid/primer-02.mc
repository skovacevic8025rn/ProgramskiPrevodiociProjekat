int max(int a, int b) {
    if (a > b) {
        return a;
    } else {
        return b;
    }
}

int main() {
    int x = 7;
    int y = 12;
    print(max(x, y));
    return 0;
}
