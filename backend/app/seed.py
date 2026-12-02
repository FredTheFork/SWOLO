from .database import Base, engine, SessionLocal
from .models import ActivityCategory
CATEGORIES = ['Gym and strength training','Powerlifting','Weightlifting','Running','Trail running','Boxing','Martial arts','Pilates','Yoga','Calisthenics','Cross-training','Cycling','Swimming','Hiking','Dance fitness','Group fitness','Sports and recreation']
def main():
    with SessionLocal() as db:
        for name in CATEGORIES:
            slug=name.lower().replace(' and ','-').replace(' ','-')
            if not db.query(ActivityCategory).filter_by(slug=slug).first(): db.add(ActivityCategory(name=name,slug=slug))
        db.commit()
if __name__ == '__main__': main()
