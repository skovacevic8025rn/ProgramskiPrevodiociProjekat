int znak(int n) {
    if (n > 0) {
        return 1;
    } else if (n == 0) {
        return 0;
    } else {
        return -1;
    }
}

int main() {
    print(znak(5));
    print(znak(0));
    print(znak(0 - 5));
    return 0;
}
