int f(int x) { return x + 1; }

int f(bool b) {
    if (b) { return 1; }
    return 0;
}

int main() {
    print(f(41));
    print(f(true));
    return 0;
}
