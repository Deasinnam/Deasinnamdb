import sys, openpyxl
wb = openpyxl.load_workbook(sys.argv[1], data_only=True)
print(wb.sheetnames)
rows = list(wb['문자 목록'].iter_rows(min_row=2, values_only=True))
for r in rows: print(r)
assert len(rows) == 7, len(rows)
if sys.argv[2:]:   # 안드로이드 8 가상 휴대폰은 시험용 MMS 내용이 다 들어가지 않아 건수 · 합계만
    assert list(wb['월별 합계'].iter_rows(values_only=True))[-1][3] == 10000
    print('엑셀 파일 확인 통과 (안드로이드 8)'); sys.exit()
cats = sorted(r[5] for r in rows)
assert cats == sorted(['카드·입출금'] * 2 + ['택배', '인증번호', '일반', '일반', '일반']), cats
mms = [r for r in rows if r[3] == '0212345678'][0]
assert mms[6] == 'Notice' and mms[7].startswith('긴 문자 본문') and mms[8] == 1, mms
assert [r for r in rows if r[4] == '보냄'][0][7] == '응 알겠어'
pay = list(wb['카드·입출금'].iter_rows(min_row=2, values_only=True))
assert sorted((r[2], r[5], r[4]) for r in pay) == [('승인', 12500, '스타벅스강남점'), ('취소', 2500, '스타벅스강남점')], pay
tot = list(wb['월별 합계'].iter_rows(values_only=True))[-1]
assert tot[3] == 10000, tot
assert wb['택배']['D2'].value == '512345678901'
print('엑셀 내용 확인 통과')
