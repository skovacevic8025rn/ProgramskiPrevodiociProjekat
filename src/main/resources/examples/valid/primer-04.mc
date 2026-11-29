int main() {
    int i = 1;
    int sum = 0;
    while (i <= 10) {
        if (i - (i / 2) * 2 == 0) {
            sum = sum + i;
        }
        i = i + 1;
    }
    print(sum);
    return 0;
}
