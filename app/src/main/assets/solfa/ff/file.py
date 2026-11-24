import os

solfapp = "<text x=\"89 142 217 264 316 408 464\" y=\"556 537 509 492 473 439 419\" fill=\"#000\" font-size=\"144.3\" font-weight=\"bold\">SOLFA++</text>"

for f in os.listdir("."):   
    if f == "file.py":
        break
    with open(f) as file:
        tmp = file.read()
    with open(f, "w") as file2:
        file2.write(tmp.replace(solfapp, ""))