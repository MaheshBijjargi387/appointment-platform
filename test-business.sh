API=http://localhost:8080/v1
JSON="Content-Type: application/json"

curl -s -o /dev/null -c cookies.tmp -X POST $API/auth/login -H "$JSON" \
  -d '{"mobile":"9876543217","password":"Test@12345"}'
CAT=$(curl -s $API/public/categories | sed -n 's/.*"id":"\([^"]*\)","name":"Healthcare".*/\1/p')

create() {
  curl -s -w " (HTTP %{http_code})" -b cookies.tmp -X POST $API/businesses -H "$JSON" \
    -d "{\"categoryId\":\"$CAT\",\"name\":\"City Dental Care\",\"phone\":\"9876543217\",\"address\":\"Main Road\",\"city\":\"Hyderabad\",\"answers\":$1}"
}

echo "--- missing answer (expect 400)"
create '{"qualification":"BDS","speciality":"Other"}'

echo; echo "--- create (expect 201)"
RESULT=$(create '{"qualification":"BDS","speciality":"Dentist"}')
echo "$RESULT"
ID=$(echo "$RESULT" | sed -n 's/.*"id":"\([^"]*\)".*/\1/p')
SLUG=$(echo "$RESULT" | sed -n 's/.*"slug":"\([^"]*\)".*/\1/p')

echo "--- public page before approval (expect 404)"
curl -s -w " (HTTP %{http_code})" $API/public/businesses/$SLUG

echo; echo "--- approve"
curl -s -w " (HTTP %{http_code})" -b cookies.tmp -X PUT $API/admin/businesses/$ID/approve

echo; echo "--- public page after approval (expect 200)"
curl -s -w " (HTTP %{http_code})" $API/public/businesses/$SLUG
echo; rm -f cookies.tmp