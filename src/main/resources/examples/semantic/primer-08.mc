int faktorijal(int n) {
    if (n < 2) { return 1; }
    return n * faktorijal(n - 1);
}

int main() {
    print(faktorijel(5));
    return 0;
}
