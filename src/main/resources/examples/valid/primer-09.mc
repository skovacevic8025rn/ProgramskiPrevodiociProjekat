int main() {
    print(jeParan(10));
    print(jeParan(7));
    return 0;
}

bool jeParan(int n) {
    if (n == 0) { return true; }
    if (n == 1) { return false; }
    return jeParan(n - 2);
}
