int main() {
    int i = 0;
    while (i < 3) {
        if (i > 0) {
            int j = 0;
            while (j < i) {
                print(j);
                j = j + 1;
            }
        }
        i = i + 1;
    }
    return 0;
}
