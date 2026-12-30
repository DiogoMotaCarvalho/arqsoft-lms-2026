# Run on aa005c3: lms-books ordered by lending number (fix 1 of messaging.md section 8) but lms-lendings still shared the processed_message key between the copy replica and the report projection.
# Result: lms-books consistent; 2 copy replicas left LENT. Repair: repair.txt (one copy left LENT before aa005c3).
